# Pinkbird 서버에 기여하기

처음이라면 **테스트 실행 → 헬스 체크 확인 → 이슈 작성 → 작업 브랜치 생성** 순서로 시작하세요. 기능을 설계할 때는 [DDD 가이드](docs/architecture.md), 컨트롤러와 오류 코드를 작성할 때는 [응답 가이드](docs/api-response.md)를 참고하세요.

## 1. 개발 환경 확인

JDK 21을 사용합니다. 프로젝트에 포함된 Gradle Wrapper가 Gradle을 준비합니다. 아래 명령은 모두 저장소 루트에서 실행하세요.

```sh
git clone https://github.com/TEAM-PINKBIRD/pinkbird-server.git
cd pinkbird-server
java -version
```

| 할 일 | macOS / Linux | Windows PowerShell |
| --- | --- | --- |
| 테스트만 실행 | `./gradlew test` | `.\gradlew.bat test` |
| 로컬 서버 실행 | `./gradlew bootRun --args='--spring.profiles.active=local'` | `.\gradlew.bat bootRun --args='--spring.profiles.active=local'` |
| 헬스 체크 | `curl -i http://localhost:8080/api/health` | `curl.exe -i http://localhost:8080/api/health` |

- **테스트**는 [test 프로필](src/test/resources/application-test.yml)의 H2를 사용합니다. 처음에는 MySQL 없이 테스트부터 실행해도 됩니다. 새 Spring 통합 테스트에서도 `@ActiveProfiles("test")`를 지정하세요.
- **로컬 서버**는 MySQL에 `pinkbird` 데이터베이스를 만들고 실행 환경에 `DB_USERNAME`, `DB_PASSWORD`를 설정한 뒤 시작합니다. [local 프로필](src/main/resources/application-local.yml)의 기본 URL은 `jdbc:mysql://localhost:3306/pinkbird`입니다. 다른 주소라면 `DB_URL`도 지정하세요. 실제 값은 개인 실행 설정에만 둡니다.
- 서버를 켠 채 다른 터미널에서 헬스 체크를 실행합니다. `200`과 `result.status` 값 `UP`을 확인하세요. 이 API는 HTTP 요청 처리 여부를 확인합니다. DB 쿼리 성공 여부는 별도 테스트가 필요합니다.

**실행이 막힌다면** IDE의 Gradle JVM과 터미널의 `JAVA_HOME`이 JDK 21을 가리키는지 확인하세요. 테스트는 통과하는데 로컬에서 테이블을 찾지 못하면 접속 스키마와 테이블 생성 여부를 확인하세요. [기본 설정](src/main/resources/application.yml)은 `ddl-auto: none`입니다. 공유 DB의 스키마를 자동 생성하도록 바꾸지 마세요.

## 2. 하나의 이슈에서 작업 시작하기

[이슈 작성 화면](https://github.com/TEAM-PINKBIRD/pinkbird-server/issues/new/choose)에서 목적, 작업 목록, 완료 조건을 적고 타입에 맞는 라벨을 고릅니다. 기능·버그 외 작업은 빈 이슈에 같은 내용을 적습니다.

| 타입 | 사용 기준 | 예시 |
| --- | --- | --- |
| `feat` | 사용자 기능 추가 | 공연 알림 예약 |
| `fix` | 잘못된 동작 수정 | 지난 시각에 알림이 예약되는 문제 |
| `refactor` | 동작을 유지하며 구조 개선 | 알림 시각 검증 분리 |
| `test` | 테스트 추가·수정 | 경계값 테스트 추가 |
| `docs` | 문서 변경 | 기여 가이드 작성 |
| `setting` | 프로젝트·도구 설정 | 포맷터 설정 |
| `deploy` | 배포·인프라 변경 | 배포 스크립트 수정 |
| `chore` | 위에 해당하지 않는 유지보수 | 미사용 파일 정리 |

아래는 예시 이슈 `#15`의 흐름입니다. 실제 작업에서는 발급된 이슈 번호로 바꾸세요.

| 위치 | 예시 |
| --- | --- |
| 이슈와 PR 제목 | `[Feat] 공연 알림 예약 기능 추가` |
| 브랜치와 라벨 | `feat/#15` · `feat` |
| PR 본문 관련 이슈 | `closes #15` |

```sh
git switch dev
git pull --ff-only origin dev
git switch -c 'feat/#15'
```

일반 작업은 최신 `dev`에서 시작해 `dev`로 PR을 엽니다. `main` 대상 PR은 같은 저장소의 `dev` 또는 `hotfix/*`에서만 허용됩니다. `closes`는 기본 브랜치인 `dev` 대상 PR에서 사용합니다. [GitHub의 이슈 연결 규칙](https://docs.github.com/en/issues/tracking-your-work-with-issues/using-issues/linking-a-pull-request-to-an-issue)을 참고하세요.

## 3. 코드 작성과 검증

- 패키지는 소문자로 작성합니다. 기존 공통 패키지 `global.apiPayload`의 대소문자는 그대로 사용합니다.
- 클래스·인터페이스·열거형은 `UpperCamelCase`, 필드·메서드는 `lowerCamelCase`, 상수는 `UPPER_SNAKE_CASE`를 사용합니다. 메서드는 `createReminder`처럼 동작을 드러내고, 클래스와 메서드에 역할을 설명하는 주석을 작성합니다.
- 요청과 응답은 `CreateReminderRequest`, `ReminderResponse`처럼 구분합니다. URL은 복수형 소문자 명사와 하이픈, JSON 필드와 쿼리 파라미터는 `camelCase`를 사용합니다.
- 테이블은 단수형 `snake_case`를 사용합니다. 기본 키는 `id`, 외래 키는 `showtime_id`, 불리언 컬럼은 `is_active`처럼 작성합니다.

### Spotless와 테스트

[빌드 설정](build.gradle)에서 Spotless가 Palantir Java Format을 사용합니다. `spotlessApply`는 파일을 직접 수정합니다. `spotlessCheck`는 포맷 차이를 검사하며, 비즈니스 규칙은 테스트와 리뷰로 확인합니다.

| 순서 | macOS / Linux | Windows PowerShell |
| --- | --- | --- |
| Java 포맷 정리 | `./gradlew spotlessApply` | `.\gradlew.bat spotlessApply` |
| 전체 검사 | `./gradlew spotlessCheck build` | `.\gradlew.bat spotlessCheck build` |

1. `git diff`로 자동 수정된 파일에 관계없는 변경이 섞였는지 봅니다.
2. 바꾼 동작의 성공·실패·경계 조건을 테스트합니다. 특정 테스트만 빠르게 확인할 때는 `./gradlew test --tests '*HealthControllerTest'`를 사용합니다. Windows는 실행 파일을 `.\gradlew.bat`으로 바꿉니다.
3. PR 전에는 전체 검사를 실행합니다. `build`에는 테스트와 REST Docs 생성이 포함됩니다. [CI](.github/workflows/ci.yml)에서 포맷 검사가 실패하면 로컬에서 `spotlessApply` 후 차이를 검토하고 다시 커밋합니다.

### 커밋과 푸시

`git add`로 필요한 파일만 선택한 뒤 `git diff --cached`로 비밀값, 임시 로그, 관련 없는 수정을 확인합니다. 커밋 제목 다음에 빈 줄을 두고 변경 내용을 적습니다.

```text
[Feat/#15] 공연 알림 예약 기능 추가

- 현재 시각과 공연 시작 시각 사이에서만 알림을 예약하도록 검증
- 예약 가능 시간의 양쪽 경계를 테스트
```

커밋 후 `git push -u origin 'feat/#15'`로 작업 브랜치를 올립니다.

## 4. PR 작성과 리뷰

[PR 템플릿](.github/pull_request_template.md)에 작업 이유, 관련 이슈, 주요 변경과 테스트 결과를 적습니다. API·DB·환경변수가 바뀌면 영향과 필요한 조치를 함께 적고, 리뷰어가 확인할 지점을 구체적으로 설명하세요.

> 예시 — 알림 시각이 공연 시작 시각과 같은 경우도 거절합니다. 경계값 테스트와 오류 코드가 기획 의도에 맞는지 확인해 주세요.

- 작성자가 팀원 1~2명을 리뷰어로 지정합니다. AI를 활용했다면 생성한 코드가 어떻게 동작하고 어떤 조건에서 실패하는지 직접 설명할 수 있어야 합니다.
- 리뷰 의견에 수정 내용이나 유지한 이유를 답합니다. 추가 커밋으로 기존 승인이 자동 취소되지는 않지만 동작이 달라졌다면 변경 지점을 알려 주세요.
- `dev`와 `main`은 [보호 규칙](https://github.com/TEAM-PINKBIRD/pinkbird-server/rules/30233958)에 따라 **팀원 1명 이상 승인과 `build-and-test` 통과**를 확인한 뒤 병합합니다. CodeRabbit의 의견은 보조 자료입니다.
- 병합 후 원격 작업 브랜치는 자동 삭제됩니다. 다음 작업 전에 로컬 `dev`를 다시 동기화합니다.

### CodeRabbit 리뷰를 수동으로 요청하려면

무료 오픈소스 리뷰를 사용하는 공개 저장소는 [Star가 10개 미만이면 수동 요청이 필요합니다](https://kb.coderabbit.ai/articles/8856795235-how-do-i-activate-coderabbit-pro-for-my-open-source-project). 변경을 한 번에 검토할 수 있도록 관련 커밋을 올린 뒤 PR의 **Conversation** 탭에 아래 명령 중 하나를 새 댓글로 작성하세요.

| 상황 | 댓글에 입력할 명령 |
| --- | --- |
| 첫 리뷰를 요청하거나 마지막 리뷰 이후 변경분을 검토할 때 | `@coderabbitai review` |
| 기존 의견과 무관하게 PR 전체를 처음부터 다시 검토할 때 | `@coderabbitai full review` |
| 리뷰 가능 횟수를 확인할 때 | `@coderabbitai reviews remaining?` |

봇이 **Review limit reached**를 표시하면 [한도 안내](https://docs.coderabbit.ai/management/rate-limits)에 따라 사용량이 회복된 후 다시 요청하세요. 횟수 확인은 리뷰를 소모하지 않습니다. 봇 댓글의 **Run configuration**에서 적용한 설정 파일과 커밋을 확인하고, 실제 리뷰 결과가 올라왔는지도 확인하세요. 한도에 걸린 검사는 리뷰를 완료한 것으로 보지 않습니다.
