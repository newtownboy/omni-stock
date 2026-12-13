# 001. 재고(Stock) 차감과 복원

- 상태: 확정
- 관련 이슈: #1

## 목적
POS·자사몰·외부몰이 같은 재고를 함께 쓴다. 주문이 들어오면 재고를 차감하고, 주문이 취소되면(보상) 차감했던 수량을 복원한다.
이 스펙은 단일 상품 재고 한 건의 규칙만 다룬다. 동시성, 저장소, 채널 구분은 다루지 않는다.

## 용어
- 재고 수량: 지금 팔 수 있는 수량. 0 이상의 정수.
- 차감: 주문 생성 시 재고 수량을 줄이는 것.
- 복원: 주문 취소(보상) 시 차감했던 수량을 되돌리는 것. 반품(검수 후 입고)과는 다른 흐름이다.

## 규칙 (인수 조건)
각 규칙은 테스트 하나와 1:1로 대응한다. 테스트의 `@DisplayName`에 규칙 ID를 붙인다.

| ID | Given | When | Then |
|---|---|---|---|
| STK-1 | 재고 10개 | 3개 차감 | 재고 7개 |
| STK-1a | 재고 10개 | 10개 차감 (경계값) | 재고 0개 |
| STK-2 | 재고 10개 | 11개 차감 | `IllegalStateException`, 재고는 10개 그대로 |
| STK-3 | 재고 10개 | 0개 또는 음수 차감 | `IllegalArgumentException` |
| STK-4 | 재고 10개에서 3개 차감 (7개) | 3개 복원 | 재고 10개 |
| STK-5 | 재고 10개 | 0개 또는 음수 복원 | `IllegalArgumentException` |
| STK-6 | - | 음수 수량으로 재고 생성 | `IllegalArgumentException` |

## 설계 결정
- `Stock`은 순수 Java 도메인 객체다. Spring에 의존하지 않는다.
- 수량 검증은 `Stock` 안의 private 메서드로 둔다. 수량을 다루는 곳이 늘어나 검증이 중복되면 `Quantity` 값 객체로 추출한다.
- "차감했던 수량만큼만 복원"이 맞는지는 `Stock`이 아니라 주문(Order)이 책임진다. `Stock`은 양수 복원을 그대로 받는다.
- 예외 타입을 나눈다. 수량 자체가 잘못된 경우(STK-3, 5, 6)는 호출자의 잘못이므로 `IllegalArgumentException`, 입력은 정상이지만 현재 재고가 부족한 경우(STK-2)는 `IllegalStateException`. API 계층에서 400과 409로 구분하는 근거가 된다.
- 재고 수량은 생성 시점부터 0 이상이어야 한다(STK-6). 이 불변식이 깨지면 STK-2의 원자성 검증도 의미가 약해진다.
- 재고를 전부 차감해 0개가 되는 것은 허용한다(STK-1a). 부족 판정의 경계(`>` vs `>=`) 실수를 막기 위한 테스트다.

## API 계약
패키지: `com.omnistock.stock.domain` / 클래스: `public class Stock`

**불변식**: 어떤 메서드 호출 후에도 `quantity() >= 0`이다. 예외가 난 호출은 상태를 바꾸지 않는다.

### `public Stock(long productId, int quantity)`
상품 ID와 초기 재고 수량으로 재고를 만든다. 상품 ID는 002에서 추가했다.

| 구분 | 내용 |
|---|---|
| 사전 조건 | `quantity >= 0` (0개짜리 재고는 허용) |
| 사후 조건 | `productId()`가 `productId`를, `quantity()`가 `quantity`를 반환한다 |
| 예외 | `quantity < 0` → `IllegalArgumentException` (STK-6) |

### `public void decrease(int quantity)`
주문 생성 시 재고를 차감한다.

| 구분 | 내용 |
|---|---|
| 사전 조건 | `quantity >= 1`, `quantity <= 현재 재고` |
| 사후 조건 | `quantity() == 이전 재고 - quantity` (STK-1, STK-1a) |
| 예외 | `quantity <= 0` → `IllegalArgumentException` (STK-3) |
| | `quantity > 현재 재고` → `IllegalStateException`, 재고는 그대로 (STK-2) |
| 검사 순서 | 수량 검증 → 재고 부족 검사 → 상태 변경 |

### `public void restore(int quantity)`
주문 취소(보상) 시 차감했던 수량을 되돌린다.

| 구분 | 내용 |
|---|---|
| 사전 조건 | `quantity >= 1` |
| 사후 조건 | `quantity() == 이전 재고 + quantity` (STK-4) |
| 예외 | `quantity <= 0` → `IllegalArgumentException` (STK-5) |
| 하지 않는 것 | 복원 수량이 실제로 차감했던 수량과 같은지는 검사하지 않는다 (Order의 책임) |

### `public int quantity()`
현재 재고 수량을 반환한다. 상태를 바꾸지 않는다.

### `public long productId()`
상품 ID를 반환한다.

### 구현 제약
- Spring을 포함한 외부 라이브러리를 import하지 않는다 (JDK와 `jakarta.persistence`만 사용, ADR-001).
- 수량 검증(1 이상)은 private 메서드 하나로 `decrease`와 `restore`가 공유한다.
- 수량 필드는 외부에서 직접 바꿀 수 없어야 한다 (setter 없음).
- 예외 메시지 문구는 자유롭게 쓰되, 원인을 알 수 있게 쓴다 (예: 요청 수량과 현재 재고 포함). 테스트는 메시지를 검증하지 않는다.

## 범위 밖
- 동시 차감(다중 스레드·다중 서버)
- 영속성(DB)
- 반품 입고
