# Pinkbird Server

Pinkbird 백엔드 서버입니다. Spring Initializr에서 Java 21, Spring Boot 4.1.4, Gradle Groovy로 초기화되었습니다.

## 처음 기여한다면

1. [기여 가이드](CONTRIBUTING.md)에서 로컬 실행과 첫 PR 절차를 확인합니다.
2. [DDD 기반 아키텍처](docs/architecture.md)에서 공연 알림 예시를 따라 기능별 책임을 나눕니다.
3. [공통 API 응답과 예외 처리](docs/api-response.md)에서 성공·실패 응답을 만들고 테스트합니다.

## 시작하기

1. Java 21과 MySQL을 설치하고 로컬 데이터베이스 `pinkbird`를 생성합니다.
2. `DB_USERNAME`, `DB_PASSWORD`를 환경변수에 설정합니다. 필요한 경우 `DB_URL`(기본 로컬 URL: `jdbc:mysql://localhost:3306/pinkbird`)도 지정합니다.
3. 로컬 프로필로 실행합니다.

```bash
./gradlew bootRun --args='--spring.profiles.active=local'
```

Windows에서는 `gradlew.bat`을 사용합니다. 운영 및 개발 서버는 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`를 모두 환경변수로 전달합니다. DB 스키마 변경 정책(Flyway 등)은 추후 결정합니다.

## 테스트와 코드 스타일

```bash
./gradlew spotlessApply
./gradlew spotlessCheck test build
```

테스트는 H2 기반으로 실행되므로 MySQL 서버와 운영 자격 증명이 필요하지 않습니다.

## API 문서

- `GET /api/health` — 공통 응답 포맷의 동작 확인
- `/swagger-ui.html` — Swagger UI
- `/v3/api-docs` — OpenAPI JSON
- `/docs/index.html` — REST Docs (빌드된 JAR에서 제공)

공통 응답 포맷은 [Muffin 백엔드의 apiPayload 구조](https://github.com/money-pin/muffin-back/tree/dev/backend/src/main/java/com/muffin/global/apiPayload)를 기반으로 적용했습니다.

```json
{
  "isSuccess": true,
  "code": "COMMON_200_001",
  "message": "성공적으로 요청을 처리했습니다.",
  "result": { "status": "UP" }
}
```

검증 실패 등에는 `isSuccess: false`, `code`, `message`, 필요한 경우 `errorDetail`(문자열 목록)이 포함됩니다. 성공 응답의 HTTP 상태는 `BaseSuccessCode.getHttpStatus()`를 사용하고, 예외는 `GeneralException`을 명시적인 오류 코드와 함께 던집니다. 인증·인가 필터의 401/403 처리기는 보안 설정 구현과 함께 연동합니다.

## 패키지 구성

도메인별 DDD 기반 레이어드 구조를 사용합니다.

- `presentation/` — Controller, DTO, Swagger 인터페이스
- `application/` — 유스케이스 흐름, 트랜잭션 경계
- `domain/` — 애그리거트, 비즈니스 규칙, Repository 인터페이스
- `infrastructure/` — 외부 시스템 및 저장소 구현체
- `global/` — 공통 응답, 예외 처리, 설정

초기 샘플은 `health/presentation`에 있습니다. 기능 개발 시 해당 도메인과 필요한 계층을 추가합니다.

## Git 컨벤션

- 기본 브랜치 `dev`, 배포 브랜치 `main`
- 브랜치명 `타입/#이슈번호` (예: `feat/#5`)
- 커밋 제목 `[Feat/#5] 회원가입 기능 추가`
- 이슈와 PR 제목 `[Feat] 회원가입 기능 추가`
- 관련 이슈에 `closes #5`를 작성합니다.
- `feat`는 `dev`로 병합하고 `main`에는 `dev` 또는 `hotfix/*` PR만 병합합니다.
- PR 승인 1명, CI 성공 필수. 작은 기능 단위로 나눠 개발합니다.

타입: `feat`, `fix`, `docs`, `setting`, `refactor`, `test`, `deploy`, `chore`.
