# DDD 기반 아키텍처 가이드

[기여 절차](../CONTRIBUTING.md) · [공통 응답과 예외](api-response.md)

**어떤 상태가 허용되는지**는 도메인이 판단하고, **무엇을 조회하고 언제 저장할지**는 애플리케이션 서비스가 결정합니다. HTTP와 DB에 관한 세부 사항은 각각 웹 계층과 인프라 계층에 둡니다.

Pinkbird는 기능을 업무 영역별로 묶고, 각 영역 안에서 책임을 계층으로 나눕니다. 도메인 주도 설계(DDD)는 팀에서 쓰는 업무 용어와 규칙을 코드에 반영하는 설계 방법입니다. 여기서는 그 규칙을 찾기 쉽고 웹 서버 없이 테스트할 수 있도록 계층형 구조를 사용합니다.

> 현재 실행 가능한 예제는 [헬스 체크](../src/main/java/com/pinkbird/server/health/presentation)입니다. 고정된 상태만 반환하므로 서비스와 저장소가 필요 없습니다. 아래 **공연 시작 전 알림 예약**은 설계 연습용입니다. 실제 API, 알림 정책, 상세 패키지명은 구현 전에 팀과 정하세요.

## 1. 사용자 행동에서 규칙 찾기

사용자가 공연 회차를 고르고 원하는 시각에 알림을 예약한다고 가정합니다. 예시 규칙은 `현재 시각 < 알림 시각 < 공연 시작 시각`입니다.

| 질문 | 코드에서 맡을 곳 |
| --- | --- |
| 요청에 알림 시각이 들어왔나? | `presentation`의 요청 DTO에서 `@NotNull`과 `@Valid`로 검증 |
| 회차가 존재하나? 언제 시작하나? | `application`의 서비스가 조회 인터페이스 호출 |
| 이 시각에 예약할 수 있나? | `domain`의 `Reminder.schedule`에서 규칙 검사 |
| 예약을 어떻게 저장하나? | `infrastructure`의 저장소 구현체가 DB에 기록 |
| 클라이언트가 받을 상태와 JSON은 무엇인가? | `presentation`의 컨트롤러와 공통 예외 처리기에서 결정 |

예를 들어 지금이 17시이고 공연이 19시에 시작한다면 18시는 허용하고 17시와 19시는 거절합니다. 같은 규칙을 이후 다른 경로에서 예약할 때도 적용하려면 `Reminder`가 생성 시점에 검사하도록 합니다.

## 2. 파일 위치 정하기

먼저 `src/main/java/com/pinkbird/server` 아래에 기능을 소유하는 도메인을 선택합니다. 아래 트리는 예시이며, 실제 필요한 파일부터 추가하세요.

```text
reminder/
├── presentation/
│   ├── ReminderController.java
│   ├── dto/CreateReminderRequest.java
│   ├── dto/ReminderResponse.java
│   └── swagger/ReminderApi.java
├── application/
│   ├── ReminderService.java
│   └── ShowtimeReader.java
├── domain/
│   ├── Reminder.java
│   ├── InvalidReminderTimeException.java
│   └── ReminderRepository.java
└── infrastructure/
    ├── JpaReminderRepository.java
    └── ShowtimeReaderAdapter.java
```

- **presentation**은 HTTP 입력을 서비스의 인자로 바꾸고 결과를 응답 DTO에 담습니다. Swagger 명세는 [HealthApi](../src/main/java/com/pinkbird/server/health/presentation/swagger/HealthApi.java)처럼 인터페이스에 두고 [컨트롤러](../src/main/java/com/pinkbird/server/health/presentation/HealthController.java)가 구현합니다.
- **application**은 사용자 작업 하나를 조율합니다. 트랜잭션을 열고 회차를 조회한 후 도메인에 판단을 맡깁니다. 다른 영역에서 시작 시각만 필요하므로 `ShowtimeReader`라는 작은 조회 인터페이스를 둡니다.
- **domain**은 상태와 규칙을 함께 관리합니다. 한 번에 일관성을 지켜야 하는 객체 묶음을 **애그리거트**라고 합니다. 외부에서 이 묶음을 변경하는 진입점이 **루트**입니다. 이 예시에서는 알림 하나가 루트이며 회원과 회차는 ID로 참조합니다.
- **infrastructure**는 저장소와 외부 연동 인터페이스를 구현합니다. 서비스는 `ReminderRepository`를 사용하고, Spring이 실제 구현체를 주입합니다. 그래서 서비스 테스트에서는 DB 대신 가짜 저장소를 넣을 수 있습니다.

여러 도메인이 공유하는 응답·예외·환경 설정은 [global](../src/main/java/com/pinkbird/server/global)에 둡니다. 공연 알림에만 해당하는 시간 규칙은 `reminder`에 둡니다.

## 3. 도메인 규칙부터 작성하기

다음 코드는 핵심 부분만 발췌한 예시입니다. 각 타입은 별도 파일에 둡니다. `Instant`는 `java.time` 타입이며, 필수 입력은 호출 전에 검증했다고 가정합니다.

```java
/** 공연 알림의 예약 가능 시간을 지킨다. */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Reminder {
    private final Long memberId;
    private final Long showtimeId;
    private final Instant remindAt;

    /** 과거와 공연 시작 이후의 알림 예약을 막는다. */
    public static Reminder schedule(
            Long memberId, Long showtimeId, Instant remindAt, Instant now, Instant startsAt) {
        if (!remindAt.isAfter(now) || !remindAt.isBefore(startsAt)) {
            throw new InvalidReminderTimeException();
        }
        return new Reminder(memberId, showtimeId, remindAt);
    }
}
```

`InvalidReminderTimeException`은 `RuntimeException`을 상속하는 도메인 예외입니다. 도메인은 거절 이유만 표현합니다. HTTP 상태와 메시지는 [예외 처리 가이드](api-response.md)에서 연결합니다.

생성자를 닫아 규칙을 거치게 하고, 시각을 인자로 받아 테스트 시점을 고정합니다. 이 예시는 저장 전 도메인 모델입니다. JPA 구현을 추가할 때는 식별자와 매핑이 필요합니다. 별도 영속 엔티티를 쓴다면 변환은 저장소 구현체가 담당합니다.

## 4. 서비스에서 조회와 저장 연결하기

```java
/** 알림 저장에 필요한 계약이다. 저장 후 생성된 식별자를 돌려준다. */
public interface ReminderRepository {
    /** 예약 정보를 저장하고 생성된 ID를 반환한다. */
    Long save(Reminder reminder);
}
```

```java
/** 회차에 필요한 정보만 조회한다. */
public interface ShowtimeReader {
    /** 회차가 없으면 빈 Optional을 반환한다. */
    Optional<Instant> findStartById(Long showtimeId);
}
```

```java
/** 한 건의 알림 예약을 트랜잭션 안에서 처리한다. */
@Service
@RequiredArgsConstructor
public class ReminderService {
    private final ShowtimeReader showtimeReader;
    private final ReminderRepository reminderRepository;
    private final Clock clock;

    /** 회차를 조회하고 유효한 예약만 저장한다. */
    @Transactional
    public Long create(Long memberId, Long showtimeId, Instant remindAt) {
        Instant startsAt = showtimeReader.findStartById(showtimeId)
                .orElseThrow(ShowtimeNotFoundException::new);
        Reminder reminder = Reminder.schedule(memberId, showtimeId, remindAt, clock.instant(), startsAt);
        return reminderRepository.save(reminder);
    }
}
```

- `ShowtimeNotFoundException`은 회차를 찾지 못한 경우를 나타내는 예시용 런타임 예외입니다. 두 예외 모두 HTTP 응답으로 변환하는 처리가 필요합니다.
- 실행하려면 두 인터페이스의 구현체와 `Clock` 빈을 등록합니다. 예를 들어 서버에서는 `Clock.systemUTC()`를 반환하는 `@Bean`을 두고, 테스트에서는 `Clock.fixed(...)`를 주입합니다.
- `memberId`는 인증된 사용자의 식별자를 전달한다고 가정합니다. 요청 본문에 담긴 임의의 회원 ID로 다른 사람의 예약을 만들 수 없도록 권한을 확인하세요.
- [기본 설정](../src/main/resources/application.yml)에서 `open-in-view`가 꺼져 있습니다. 조회 응답에 필요한 연관 데이터는 트랜잭션 안에서 읽어 반환하세요. 컨트롤러에서 지연 로딩에 의존하면 응답 생성 중 실패할 수 있습니다.

## 5. 어느 테스트가 실패해야 하는지 정하기

| 테스트 | 확인할 내용 |
| --- | --- |
| `ReminderTest` | 현재·공연 시작 시각과 같거나 범위를 벗어나면 거절하고 중간 시각은 허용 |
| `ReminderServiceTest` | 없는 회차 또는 잘못된 시각이면 저장 호출 0회, 성공하면 생성된 ID 반환 |
| 저장소 통합 테스트 | 실제 매핑으로 저장·재조회한 값이 일치하는지 확인. MySQL에만 있는 동작은 별도 검증 |
| `ReminderControllerTest` | 요청 누락, 회차 없음, 시간 위반, 생성 성공에 대해 HTTP 상태와 JSON 검증 |

도메인 테스트에는 Spring이 필요 없습니다. 아래처럼 시간의 경계부터 확인할 수 있습니다.

```java
/** 공연 시작 시각에 도달한 알림은 예약할 수 없다. */
@Test
void rejectsReminderAtShowtimeStart() {
    Instant now = Instant.parse("2026-12-25T08:00:00Z");
    Instant startsAt = now.plusSeconds(7200);
    assertThrows(InvalidReminderTimeException.class,
            () -> Reminder.schedule(1L, 2L, startsAt, now, startsAt));
}
```

다음으로 [성공과 실패를 공통 응답으로 변환](api-response.md)하고 [기여 가이드](../CONTRIBUTING.md)에 따라 전체 검사를 실행하세요.
