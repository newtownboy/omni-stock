# 002. 주문(Order) 생성과 취소

- 상태: 확정
- 관련 이슈: #4

## 목적
`Stock.restore`는 양수면 다 받아서, 차감한 적 없는 수량도 복원된다(#4).
주문이 "어떤 상품을 몇 개 차감했는지" 기억하고, 취소할 때 그만큼만 되돌리게 한다.
이 스펙은 순수 Java 도메인만 다룬다. 저장소, 트랜잭션, 결제, 동시성은 다루지 않는다.

## 용어
- 주문 라인: 상품 하나와 그 수량. 주문은 라인 1개 이상으로 이뤄진다.
- 주문 생성: 모든 라인만큼 재고를 차감하고 주문을 만든다.
- 주문 취소: 주문이 차감했던 수량만큼 재고를 되돌리고 주문을 취소 상태로 바꾼다.

## 규칙 (인수 조건)
각 규칙은 테스트 하나와 1:1로 대응한다. 테스트의 `@DisplayName`에 규칙 ID를 붙인다.
아래에서 `재고(1:10)`은 상품 1의 재고가 10개라는 뜻이다.

### 생성
| ID | Given | When | Then |
|---|---|---|---|
| ORD-1 | 재고(1:10), 재고(2:5) | [상품1 3개, 상품2 2개] 주문 생성 | 상태 CREATED, 재고(1:7), 재고(2:3), 주문 라인 2개 보관 |
| ORD-2 | 재고(1:10), 재고(2:1) | [상품1 3개, 상품2 2개] 주문 생성 | `IllegalStateException`, 재고(1:10), 재고(2:1) 그대로 |
| ORD-3 | - | 라인 없이 주문 생성 | `IllegalArgumentException` |
| ORD-4 | 재고(1:10) | [상품1 3개, 상품1 8개] 주문 생성 | `IllegalArgumentException`, 재고(1:10) 그대로 |
| ORD-5 | 재고(1:10) | [상품1 3개, 상품2 1개] 주문 생성 (상품2 재고 없음) | `IllegalArgumentException`, 재고(1:10) 그대로 |
| ORD-6 | - | 0개 또는 음수 수량으로 주문 라인 생성 | `IllegalArgumentException` |

### 취소
| ID | Given | When | Then |
|---|---|---|---|
| ORD-7 | ORD-1로 만든 주문 (재고 1:7, 2:3) | 취소 | 상태 CANCELED, 재고(1:10), 재고(2:5) |
| ORD-8 | ORD-7로 취소된 주문 (재고 1:10, 2:5) | 한 번 더 취소 | 예외 없음, 상태 CANCELED, 재고(1:10), 재고(2:5) 그대로 |
| ORD-9 | 재고(1:10)에서 주문A 3개, 주문B 2개 생성 (재고 1:5) | 주문A 취소 | 재고(1:8). 주문B가 차감한 2개는 되돌리지 않는다 |
| ORD-10 | ORD-1로 만든 주문 (재고 1:7, 2:3) | 상품2 재고를 빼고 취소 | `IllegalArgumentException`, 상태 CREATED, 재고(1:7), 재고(2:3) 그대로 |

### 라인 보관
| ID | Given | When | Then |
|---|---|---|---|
| ORD-11 | [상품1 3개] 리스트로 만든 주문 | 넘겨준 리스트에 라인 추가, `lines()`에 라인 추가 시도 | 주문 라인은 [상품1 3개] 그대로, `lines()` 수정은 `UnsupportedOperationException` |

## 설계 결정
- 상품 ID는 `Stock`에 둔다(`Stock(long productId, int quantity)`). 지금은 상품에 ID 말고 쓸 정보가 없어서 `Product` 클래스는 만들지 않는다. 상품명이나 가격이 필요해지면 그때 만든다.
- 주문 상태는 `CREATED`, `CANCELED` 두 개로 시작한다. 결제 상태는 가상 PG를 붙일 때 추가한다.
- `Order`가 `Stock`을 직접 호출한다. 생성(`place`)에서 차감하고, 취소(`cancel`)에서 자기 라인만큼만 복원한다. 복원 수량이 맞는지는 `Order`가 책임진다는 001의 결정을 따른다. 저장소에서 꺼내고 트랜잭션을 거는 일은 나중에 애플리케이션 서비스가 맡는다.
- 원자성: 모든 라인을 먼저 검사하고, 다 통과하면 그때 차감한다. 차감 도중에는 실패할 일이 없게 만든다(ORD-2, ORD-5).
- 같은 상품이 두 라인에 나오면 막는다(ORD-4). 라인별로만 검사하면 3개, 8개가 각각 통과하고 합계 11개에서 두 번째 차감이 실패해, 첫 번째 차감만 남는다.
- 중복 취소는 아무 일도 하지 않는다(ORD-8). 재시도나 보상이 여러 번 와도 재고가 두 번 복원되지 않는 게 핵심이다. 이미 취소된 주문이면 재고를 찾거나 검사하지도 않고 바로 끝낸다.
- 취소도 생성과 같은 순서를 따른다. 필요한 재고를 모두 찾은 뒤에 복원하고, 마지막에 상태를 바꾼다(ORD-10).
- 예외 구분은 001과 같다. 호출자가 잘못 넘긴 값(빈 라인, 중복 상품, 없는 재고, 0 이하 수량)은 `IllegalArgumentException`, 값은 맞지만 재고가 부족하면 `IllegalStateException`.
- 재고 부족 판정은 `stock.quantity() < line.quantity()`로 `Order`에서 먼저 한다. `Stock.decrease`의 검사와 같은 규칙이 두 곳에 생기지만, `decrease`는 마지막 안전장치로 남긴다. 이런 판정이 더 늘어나면 `Stock`에 조회 메서드로 옮긴다.

## API 계약
패키지: `com.omnistock.order.domain`

**불변식**: 예외가 난 `place`, `cancel`은 어떤 `Stock`도, 주문 상태도 바꾸지 않는다. 한 주문이 복원하는 수량의 합은 그 주문이 차감한 수량의 합을 넘지 않는다.

### `Stock` 변경 (`com.omnistock.stock.domain`)
| 변경 | 내용 |
|---|---|
| 생성자 | `public Stock(long productId, int quantity)`. 수량 규칙(STK-6)은 그대로 |
| 추가 | `public long productId()` 상품 ID를 반환한다 |

`productId` 값 자체는 검증하지 않는다. ID 발급은 저장소를 붙일 때 정한다.

### `public record OrderLine(long productId, int quantity)`
| 구분 | 내용 |
|---|---|
| 사전 조건 | `quantity >= 1` |
| 예외 | `quantity <= 0` → `IllegalArgumentException` (ORD-6) |

### `public enum OrderStatus`
`CREATED`, `CANCELED`

### `public class Order`
생성자는 `private`이다. 주문은 `place`로만 만든다.

#### `public static Order place(List<OrderLine> lines, List<Stock> stocks)`
재고를 차감하고 주문을 만든다. `stocks`에서 라인의 `productId`와 같은 `Stock`을 찾아 쓴다.

| 구분 | 내용 |
|---|---|
| 사전 조건 | 라인이 1개 이상, 라인끼리 `productId`가 겹치지 않음, 모든 라인의 재고가 `stocks`에 있음, 모든 라인의 재고가 충분함 |
| 사후 조건 | `status() == CREATED`, 각 라인의 재고가 라인 수량만큼 줄어듦, `lines()`가 넘긴 라인을 같은 순서로 반환 (ORD-1) |
| 예외 | 라인이 비어 있음 → `IllegalArgumentException` (ORD-3) |
| | 같은 `productId` 라인이 두 개 이상 → `IllegalArgumentException` (ORD-4) |
| | 라인의 재고가 `stocks`에 없음 → `IllegalArgumentException` (ORD-5) |
| | 재고 부족 → `IllegalStateException` (ORD-2) |
| 검사 순서 | 빈 라인 → 중복 상품 → 재고 찾기 → 재고 부족 → 전부 차감 → 주문 생성 |

#### `public void cancel(List<Stock> stocks)`
주문이 차감했던 수량만큼 재고를 되돌리고 취소 상태로 바꾼다.

| 구분 | 내용 |
|---|---|
| 사후 조건 | `status() == CANCELED`, 각 라인의 재고가 라인 수량만큼 늘어남 (ORD-7, ORD-9) |
| 이미 취소됨 | 아무것도 하지 않고 끝낸다. 예외 없음, 재고 변화 없음 (ORD-8) |
| 예외 | 라인의 재고가 `stocks`에 없음 → `IllegalArgumentException`, 상태와 재고 그대로 (ORD-10) |
| 검사 순서 | 이미 취소됐는지 → 재고 찾기 → 전부 복원 → 상태 변경 |

#### `public OrderStatus status()`
현재 상태를 반환한다.

#### `public List<OrderLine> lines()`
주문 라인을 반환한다. 반환한 리스트로 주문 내용을 바꿀 수 없어야 한다.

### 구현 제약
- Spring을 포함한 외부 라이브러리를 import하지 않는다 (JDK와 `jakarta.persistence`만 사용, ADR-001).
- 라인 목록은 생성 시점에 복사해서 보관한다. 넘겨준 리스트를 나중에 바꿔도 주문이 바뀌지 않아야 한다.
- setter를 두지 않는다. 상태는 `cancel`로만 바뀐다.
- 예외 메시지는 원인을 알 수 있게 쓴다(상품 ID, 요청 수량, 현재 재고 등). 테스트는 메시지를 검증하지 않는다.

## 범위 밖
- 같은 주문을 동시에 두 번 취소하는 경우. 오늘은 단일 스레드 테스트까지만 하고, DB를 붙인 뒤 락이나 조건부 업데이트로 다룬다.
- 저장소, 트랜잭션, 주문 ID 발급
- 결제 상태와 가상 PG
- `restore` 오버플로(#5)
- 부분 취소(라인 일부만 취소)
