# 공통 API 응답과 예외 처리

[기여 절차](../CONTRIBUTING.md) · [DDD 기반 아키텍처](architecture.md)

**성공하면 컨트롤러에서 `ApiResponse.onSuccess`를 호출합니다. 실패하면 예외를 통해 공통 처리기로 전달합니다.** HTTP 상태와 JSON의 업무 코드는 같은 코드 객체에서 가져옵니다.

## 1. 현재 서버에서 확인하기

[로컬 서버를 실행](../CONTRIBUTING.md)한 후 아래 요청을 보내세요. Windows PowerShell에서는 `curl.exe`를 사용합니다.

```sh
curl -i http://localhost:8080/api/health
curl -i -X POST http://localhost:8080/api/health
curl -i http://localhost:8080/api/unknown
```

첫 번째 요청은 `200 OK`입니다. [HealthController](../src/main/java/com/pinkbird/server/health/presentation/HealthController.java)가 `HealthResponse`를 감싸서 반환합니다.

```json
{
  "isSuccess": true,
  "code": "COMMON_200_001",
  "message": "성공적으로 요청을 처리했습니다.",
  "result": { "status": "UP" }
}
```

두 번째 요청은 조회 전용 경로에 POST를 보내므로 `405 Method Not Allowed`입니다.

```json
{
  "isSuccess": false,
  "code": "COMMON_405_001",
  "message": "지원하지 않는 HTTP 메서드입니다."
}
```

세 번째 요청은 `404`와 `COMMON_404_001`을 반환합니다. [HealthControllerTest](../src/test/java/com/pinkbird/server/health/presentation/HealthControllerTest.java)에서 세 경우를 확인할 수 있습니다.

### 클라이언트와 지킬 약속

| 필드 | 읽는 방법 |
| --- | --- |
| `isSuccess` | 성공 여부를 나타내는 불리언입니다. JSON 키는 `isSuccess`입니다. |
| `code` | 같은 HTTP 상태 안에서 원인을 구분합니다. 클라이언트의 분기에는 이 값을 사용합니다. |
| `message` | 사용자에게 보여 줄 기본 안내입니다. 문구가 바뀔 수 있습니다. |
| `result` | 성공 데이터가 `null`이면 키를 생략합니다. 빈 목록은 `[]`로 남습니다. 실패 응답에는 없습니다. |
| `errorDetail` | 실패의 상세 설명을 담는 문자열 배열입니다. `null`이거나 비어 있으면 키를 생략합니다. |

필드 이름과 생략 조건은 [ApiResponse](../src/main/java/com/pinkbird/server/global/apiPayload/ApiResponse.java)에 정의되어 있습니다. 예를 들어 목록 조회 결과가 0건이면 빈 목록을 반환해 클라이언트가 배열을 그대로 순회하도록 합니다.

## 2. 성공 응답 작성하기

[GeneralSuccessCode](../src/main/java/com/pinkbird/server/global/apiPayload/code/GeneralSuccessCode.java)에서 조회·일반 성공은 `OK`, 리소스 생성은 `CREATED`를 사용합니다.

[알림 예약 예시](architecture.md)의 컨트롤러에서 서비스가 돌려준 ID를 응답 DTO로 바꿉니다. 아래는 메서드 본문 예시입니다. `ReminderResponse`는 `Long reminderId`를 갖는 record이고, `request`는 검증을 마친 요청 DTO입니다.

```java
Long id = reminderService.create(memberId, showtimeId, request.remindAt());
GeneralSuccessCode code = GeneralSuccessCode.CREATED;
return ResponseEntity.status(code.getHttpStatus())
        .body(ApiResponse.onSuccess(code, new ReminderResponse(id)));
```

반환 타입은 `ResponseEntity<ApiResponse<ReminderResponse>>`입니다. HTTP `201`과 `COMMON_201_001`이 함께 내려갑니다. `ResponseEntity.ok(...)`로 감싸면 HTTP가 `200`으로 고정되므로 주의하세요.

결과 데이터 없이 성공 메시지만 반환할 때는 `ResponseEntity<ApiResponse<Void>>`를 사용합니다.

```java
GeneralSuccessCode code = GeneralSuccessCode.OK;
return ResponseEntity.status(code.getHttpStatus()).body(ApiResponse.onSuccess(code));
```

이 경우 HTTP `200`에 공통 본문이 있고 `result`가 생략됩니다. `204 No Content`를 선택한 API에서는 본문 자체를 보내지 않습니다.

## 3. 어떤 오류 처리 방법을 쓸까?

### 입력 형식이나 필수 값이 잘못된 경우

DTO에 Jakarta Validation 제약을 선언하고 컨트롤러에서 `@Valid @RequestBody`로 받습니다. 예를 들어 `remindAt`에 `@NotNull(message = "알림 시각은 필수입니다.")`을 지정하고 빈 JSON 객체를 보내면 필드 검증 오류는 다음 형태입니다.

```json
{
  "isSuccess": false,
  "code": "COMMON_400_002",
  "message": "요청 값 검증에 실패했습니다.",
  "errorDetail": ["remindAt: 알림 시각은 필수입니다."]
}
```

[GeneralExceptionAdvice](../src/main/java/com/pinkbird/server/global/apiPayload/handler/GeneralExceptionAdvice.java)가 필드 오류를 모아 응답합니다. 오류의 배열 순서에 의존하지 마세요.

| 상황 | HTTP | `code` |
| --- | --- | --- |
| JSON을 읽을 수 없음 | 400 | `COMMON_400_001` |
| DTO 검증 실패, 필수 파라미터 누락, 파라미터 타입 불일치 | 400 | `COMMON_400_002` |
| 없는 경로 | 404 | `COMMON_404_001` |
| 지원하지 않는 HTTP 메서드 | 405 | `COMMON_405_001` |
| 지원하지 않는 요청 Content-Type | 415 | `COMMON_415_001` |
| 처리하지 않은 예외 | 500 | `COMMON_500_001` |

### 기존 오류 코드로 설명할 수 있는 경우

HTTP 오류로 변환하는 지점에서 [GeneralErrorCode](../src/main/java/com/pinkbird/server/global/apiPayload/code/GeneralErrorCode.java)와 [GeneralException](../src/main/java/com/pinkbird/server/global/apiPayload/exception/GeneralException.java)을 사용합니다.

```java
throw new GeneralException(GeneralErrorCode.NOT_FOUND, "해당 공연 회차를 찾을 수 없습니다.");
```

위 예시는 HTTP `404`, `code`는 `COMMON_404_001`, `message`는 기본 문구인 “요청한 리소스를 찾을 수 없습니다.”입니다. 전달한 설명은 `errorDetail` 배열에 들어갑니다.

> 상세 설명을 생략하면 현재 처리기는 기본 문구를 `errorDetail`에도 담습니다. 상세 설명에 원본 예외 메시지, SQL, 토큰, 이메일 등 내부 정보나 개인정보를 넣지 마세요. 예상하지 못한 오류는 공통 500 처리기에 맡깁니다.

### 도메인 규칙 위반을 별도로 구분할 경우

[아키텍처 예시](architecture.md)에서는 없는 회차와 잘못된 알림 시각을 서로 다른 예외로 표현했습니다. 이 예외를 그대로 두면 현재의 포괄 처리기가 `500`으로 응답합니다. 새 예외에는 반드시 응답으로 바꾸는 경로와 테스트를 함께 추가하세요.

**아래는 추가할 코드의 예시**입니다. 현재 등록된 API나 코드가 아닙니다. 클라이언트가 알림 시각 오류를 따로 처리해야 한다고 가정합니다.

1. 기존 코드와 중복되지 않는지 확인하고 `reminder/presentation`에 [BaseErrorCode](../src/main/java/com/pinkbird/server/global/apiPayload/code/BaseErrorCode.java)를 구현하는 enum을 정의합니다. Lombok의 `@Getter`가 [BaseCode](../src/main/java/com/pinkbird/server/global/apiPayload/code/BaseCode.java)의 세 메서드를 제공합니다.

```java
/** 알림 예약 API에서 구분해야 하는 오류다. */
@Getter
@AllArgsConstructor
public enum ReminderErrorCode implements BaseErrorCode {
    INVALID_TIME(HttpStatus.BAD_REQUEST, "REMINDER_400_001", "공연 시작 전의 미래 시각을 선택해 주세요.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
```

2. 아래는 기존 `GeneralExceptionAdvice` 안에 추가하는 두 메서드입니다. 같은 클래스의 `private toResponse`를 재사용합니다. 도메인 예외에는 HTTP 상태나 응답 DTO를 넣지 않습니다.

```java
/** 회차 조회 실패를 기존 404 응답으로 변환한다. */
@ExceptionHandler(ShowtimeNotFoundException.class)
public ResponseEntity<ApiResponse<?>> handleMissingShowtime(ShowtimeNotFoundException ex) {
    return toResponse(GeneralErrorCode.NOT_FOUND, List.of("해당 공연 회차를 찾을 수 없습니다."));
}

/** 알림 시각 규칙을 위반하면 예약 전용 오류 코드를 반환한다. */
@ExceptionHandler(InvalidReminderTimeException.class)
public ResponseEntity<ApiResponse<?>> handleInvalidReminderTime(InvalidReminderTimeException ex) {
    return toResponse(ReminderErrorCode.INVALID_TIME, List.of());
}
```

3. 같은 실패를 두 번 변환하지 않도록 한 경로만 선택합니다. 이 예시의 `ShowtimeNotFoundException`은 위 메서드에서 직접 변환하므로 별도로 `GeneralException`으로 감싸지 않습니다. 성공도 전용 코드가 필요하다면 [BaseSuccessCode](../src/main/java/com/pinkbird/server/global/apiPayload/code/BaseSuccessCode.java)를 구현합니다.

## 4. 테스트와 문서 마무리

- **MockMvc**로 HTTP 상태, `isSuccess`, `code`, `result` 또는 `errorDetail`의 존재 여부를 검증합니다. 공통 팩토리만 확인할 때는 [ApiResponseTest](../src/test/java/com/pinkbird/server/global/apiPayload/ApiResponseTest.java)를 참고하세요.
- **알림 예약 예시**라면 성공 `201`, 필수 값 누락 `400`, 유효하지 않은 시각 `400`, 없는 회차 `404`를 검증합니다. 두 `400`의 업무 코드가 달라야 합니다. 예기치 않은 실패에서는 내부 정보가 노출되지 않는지도 확인합니다.
- **Swagger**는 컨트롤러가 구현하는 [API 인터페이스](../src/main/java/com/pinkbird/server/health/presentation/swagger/HealthApi.java)에 명세하고 `/swagger-ui.html`과 `/v3/api-docs`에서 확인합니다.
- **REST Docs**는 테스트의 `.andDo(document("health"))`처럼 고유한 이름으로 스니펫을 생성합니다. [index.adoc](../src/docs/asciidoc/index.adoc)에 해당 이름으로 요청·응답을 연결합니다. `./gradlew build` 후 실행한 JAR의 `/docs/index.html`에서 확인합니다.

### 처리 범위 주의

서블릿의 `/error` 요청은 [ApiErrorController](../src/main/java/com/pinkbird/server/global/apiPayload/handler/ApiErrorController.java)가 HTTP 상태에 맞는 첫 공통 오류를 선택합니다. 대응하는 상태가 없으면 500으로 처리합니다. 세부 업무 오류는 위의 명시적 예외 처리로 구분하세요.

`AUTH_401_001`과 `AUTH_403_001` 코드는 정의되어 있습니다. 인증·인가 필터를 도입할 때는 MVC 밖에서 발생한 오류도 같은 JSON으로 내려가도록 별도 처리기와 통합 테스트를 추가해야 합니다.
