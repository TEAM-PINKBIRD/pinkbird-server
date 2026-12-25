# Pinkbird 서버 AI 개발 지침

이 저장소에서 코드를 작성하거나 검토할 때 적용한다. 팀원이 변경 이유와 실패 조건을 직접 설명할 수 있도록 한국어로 간결하게 보고한다. 코드 식별자와 명령은 원문을 유지한다.

## 작업 시작

1. 이슈의 목적과 완료 조건을 확인한다. 현재 브랜치와 `git status --short`를 확인하고, 기존 사용자 변경은 보존한다. 원격 작업이라면 기준 브랜치와 최신 커밋을 확인한다.
2. [README](README.md), [빌드 설정](build.gradle), 변경 대상과 가장 가까운 테스트를 읽는다. `CONTRIBUTING.md`, `docs/architecture.md`, `docs/api-response.md`가 있으면 해당 부분을 참고한다. 문서의 예시 기능이나 가상 오류 코드를 실제 요구사항으로 가정하지 않는다.
3. 기존 동작과 변경할 동작을 구분한다. 요구사항에 없는 의존성, 공개 API 변경, 대규모 패키지 이동, DB 스키마 변경은 끼워 넣지 않는다. 불명확한 정책이 결과를 바꾸면 가정과 영향을 먼저 알린다.

## DDD 기반 설계와 코드 작성

Pinkbird는 도메인 주도 설계(DDD)를 기반으로 업무 영역별로 패키지를 나누고, 각 영역 안에서 계층별 책임을 구분한다. 팀이 사용하는 업무 용어를 코드에 반영한다.

- Java 21, Spring Boot, Gradle Wrapper를 사용한다. 버전과 의존성은 `build.gradle`을 따른다. 새 패키지는 소문자를 사용하고 기존 `global.apiPayload`의 대소문자를 유지한다.
- 기능은 `com.pinkbird.server.<도메인>` 아래에 둔다. 동작에 필요한 계층만 작성한다. 모든 새 클래스와 메서드에 역할과 필요한 제약을 설명하는 짧은 주석을 남긴다.
- `presentation`에서 요청 검증, 사용자 입력 변환, 응답 DTO 생성을 담당한다. Swagger 어노테이션은 `presentation/swagger/*Api` 인터페이스에 모으고 컨트롤러가 구현한다. [HealthController](src/main/java/com/pinkbird/server/health/presentation/HealthController.java)를 참고한다.
- `application`은 유스케이스와 트랜잭션을 조율한다. 조회 시 `open-in-view: false`를 고려해 필요한 데이터를 트랜잭션 안에서 읽는다. 변경 작업에는 롤백과 중복 요청의 영향을 확인한다.
- `domain`은 애그리거트의 상태 변경과 규칙을 관리한다. 저장소 인터페이스는 도메인에 두고 DB·외부 API 구현은 `infrastructure`에 둔다. 도메인 규칙을 HTTP, 컨트롤러 DTO, 외부 SDK에 결합하지 않는다.
- 한 애그리거트 안의 상태 변경은 루트를 통해 수행한다. 서로 다른 애그리거트는 ID 참조를 우선한다. 예를 들어 알림 예약은 회원과 공연 회차의 ID를 보관하고, 회차 시작 시각이 필요하면 애플리케이션 서비스가 조회한다.
- 다른 도메인과 협력할 때는 필요한 정보만 공개된 조회 서비스나 인터페이스로 가져온다. 상대 도메인의 저장소 구현체에 직접 의존하거나 순환 의존성을 만들지 않는다. 기존 계약으로 충분하면 새 추상화를 추가하지 않는다.
- URL은 복수형 소문자 명사와 하이픈, JSON과 쿼리는 `camelCase`를 사용한다. 테이블은 단수형 `snake_case`, PK는 `id`, FK는 `<대상>_id`를 사용한다.

## 응답과 예외

- JSON 응답은 [ApiResponse](src/main/java/com/pinkbird/server/global/apiPayload/ApiResponse.java)의 팩토리로 만든다. HTTP 상태와 본문의 업무 코드는 같은 코드 객체에서 결정한다. 성공 예시는 `ResponseEntity.status(code.getHttpStatus()).body(ApiResponse.onSuccess(code, dto))`이다. 엔티티를 직접 노출하지 않는다.
- `200 OK`로 성공 메시지만 반환하면 `onSuccess(code)`를 사용해 `result`를 생략한다. 목록 조회 결과가 0건이면 `result: []`를 유지한다. 계약이 `204 No Content`이면 `ResponseEntity.noContent().build()`로 본문 전체를 생략한다.
- JSON의 `isSuccess`, `code`, `message`를 유지한다. 실패 응답에서는 `result`를 생략하고, `errorDetail`은 상세 설명이 있는 경우에만 문자열 배열로 보낸다.
- 도메인 규칙 위반은 HTTP에 의존하지 않는 예외로 표현한다. [GeneralExceptionAdvice](src/main/java/com/pinkbird/server/global/apiPayload/handler/GeneralExceptionAdvice.java) 등 웹 경계에서 기존 공통 오류 코드로 매핑할 수 있는지 먼저 확인한다. 웹 계층에서 오류 코드가 정해져 있으면 `GeneralException`을 사용할 수 있다. 새 예외가 의도치 않게 500으로 처리되지 않도록 매핑과 테스트를 함께 추가한다.
- `GeneralException`의 상세 메시지는 클라이언트에 전달된다. 응답에 원본 예외 메시지, 스택 트레이스, SQL을 노출하지 않는다. 서버 로그에는 장애 분석에 필요한 예외 정보를 남길 수 있다. 예외 메시지와 원인 예외에 포함된 민감한 값도 기록 전에 제거하거나 마스킹한다.
- 실제 비밀번호, 인증 토큰, 개인정보와 민감한 요청 값을 로그·테스트 데이터·PR에 남기지 않는다. 응답에는 권한과 API 계약에 따라 허용된 정보만 포함한다. 환경변수는 이름만 문서화한다.
- API 변경 시 Swagger와 관련 REST Docs 테스트 및 `src/docs/asciidoc/index.adoc`도 확인한다.

## 검증

| 변경 범위 | 최소한 확인할 내용 |
| --- | --- |
| 도메인·서비스 | 정상·실패·경계값, 실패 시 저장이나 외부 호출 여부 |
| HTTP·예외 | MockMvc로 HTTP 상태와 JSON 코드, 선택 필드의 포함·생략 확인. 204는 본문이 비어 있는지 검증 |
| 영속성 | 테스트 프로필에서 매핑·쿼리 검증. H2와 MySQL 동작 차이는 명시 |
| 문서·설정 | 상대 링크, 예시와 실제 구현의 일치, YAML 구문과 지원 키, 변경 범위 |

Java 변경 후에는 다음 순서로 실행한다. Windows PowerShell에서는 `./gradlew` 대신 `.\gradlew.bat`을 사용한다.

```sh
./gradlew spotlessApply
git diff
./gradlew spotlessCheck build
git diff --check
```

`spotlessApply`는 관계없는 파일도 수정할 수 있으므로 작업 전후 차이를 비교한다. 테스트에는 `test` 프로필과 H2를 사용하고 실제 운영 DB로 대체하지 않는다. 실패한 테스트를 삭제하거나 검사 규칙을 약화하지 않는다. 실행할 수 없었던 검사는 원인과 함께 표시한다.

## GitHub와 인수인계

- 이슈와 PR 제목은 `[Feat] 공연 알림 예약 기능 추가`처럼 맞춘다. 일반 작업은 `dev`에서 `타입/#이슈번호`로 분기한다. 타입은 `feat`, `fix`, `refactor`, `test`, `docs`, `setting`, `deploy`, `chore`를 사용한다.
- 커밋 제목은 `[Feat/#15] 공연 알림 예약 기능 추가`처럼 쓰고 빈 줄 뒤에 세부 변경을 적는다. [PR 양식](.github/pull_request_template.md)에 맞춰 `dev` 대상 PR 본문에 `closes #15`처럼 실제 이슈를 연결한다.
- `main`에는 같은 저장소의 `dev` 또는 `hotfix/*` PR만 허용한다. 보호 규칙을 우회하거나 직접 푸시하지 않는다. 팀원 승인 1명과 [CI](.github/workflows/ci.yml)의 `build-and-test`가 필요하다. AI 리뷰는 참고 자료다.
- PR 생성, 리뷰 게시, 병합, 배포, 권한 변경은 요청받은 범위에서만 수행한다. 리뷰 요청만 받은 경우 외부 게시나 코드 수정 없이 결함과 재현 조건을 우선 보고한다.

## 작업 완료 보고

팀원이 변경 사항과 실패 조건을 직접 설명할 수 있도록 아래 순서로 간결하게 보고한다. 단순 문서·설정 변경에서는 해당하지 않는 항목을 생략한다.

1. **변경 내용과 이유** — 무엇이 왜 달라졌는지 설명한다.
2. **동작 흐름** — 주요 요청이 어떤 계층을 거치는지 설명한다. API 계약이 바뀌면 요청·응답 예시와 기존 클라이언트에 미치는 영향을 포함한다.
3. **설계 결정** — 중요한 선택의 근거와 검토한 대안의 차이를 적는다.
4. **실패 조건** — 예외, 경계값, 실패 시 저장이나 외부 호출에 미치는 영향을 설명한다.
5. **검증 결과** — 추가·수정한 테스트와 실제 실행한 명령, 결과, 실행하지 못한 검사의 사유를 구분한다.
6. **남은 위험** — 사람이 확인할 사항과 확인 방법을 적는다.
