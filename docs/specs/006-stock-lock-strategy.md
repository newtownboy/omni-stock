# 006. 재고 락 방식 선택

- 상태: 검토 중
- 관련: `docs/specs/004-concurrency.md`

## 목적
한 상품에 주문이 몰릴 때 어떤 락 방식이 맞는지 같은 조건에서 재 보려고 한다. 재고를 바꾸는 방식을 설정으로 고를 수 있게 하고, 세 방식이 모두 같은 규칙을 지키는지 확인한다.
측정이 끝나면 ADR-002에서 남길 방식을 정하고 나머지는 지운다.

## 설정
| 키 | 값 | 기본값 |
|---|---|---|
| `omni-stock.stock-lock.strategy` | `pessimistic`, `conditional`, `optimistic` | `pessimistic` |
| `omni-stock.stock-lock.max-attempts` | 낙관적 락 충돌 때 최대 시도 횟수(첫 시도 포함), 1 이상 | 20 |

없는 방식 이름이나 1보다 작은 시도 횟수를 넣으면 앱이 뜨지 않는다.

## 세 방식
| 방식 | 재고를 바꾸는 법 | 동시에 바꾸려 할 때 |
|---|---|---|
| pessimistic | `SELECT ... FOR UPDATE`로 읽고 도메인이 계산한 값을 저장 | 읽을 때부터 앞 트랜잭션의 커밋을 기다림 |
| conditional | `UPDATE stock SET quantity = quantity - ? WHERE product_id = ? AND quantity >= ?` | UPDATE에서 기다렸다가 최신 값으로 조건을 다시 봄 |
| optimistic | 락 없이 읽고 `WHERE product_id = ? AND version = ?`로 저장 | 늦은 쪽이 0행을 바꾸고 새 트랜잭션에서 처음부터 다시 시도 |

## 규칙
LOCK-1~5는 세 방식 모두에 적용한다.

| ID | Given | When | Then |
|---|---|---|---|
| LOCK-1 | 004의 CON-1~3과 같음 | 같음 | 세 방식 모두 CON-1~3을 지킨다 |
| LOCK-2 | 재고(1:10), 재고(2:1) | [상품1 3개, 상품2 2개] 주문 | `InsufficientStockException`. 재고(1:10), 재고(2:1), 주문 0건. 라인 순서를 바꿔도 같다 |
| LOCK-3 | 재고(1:1), 상품2 재고 없음 | [상품1 5개, 상품2 1개] 주문 (수량 부족과 없는 상품이 같이 있음) | `InvalidOrderException`이 먼저. 재고(1:1), 주문 0건. 라인 순서를 바꿔도 같다 |
| LOCK-4 | 재고(1:1000), 재고(2:1000) | [1, 2] 순서 주문과 [2, 1] 순서 주문을 1개씩, 20건씩 동시에 | 40건 모두 성공(데드락 없음), 재고(1:960), 재고(2:960) |
| LOCK-5 | 재고(1:10), 재고(2:10) | [상품1 3개, 상품2 2개] 주문 1건, 이어서 취소 | 주문과 취소에서 각각 재고 UPDATE 문이 상품마다 정확히 한 번 실행된다. 최종 재고(1:10), 재고(2:10) |

LOCK-6~8은 낙관적 락에만 적용한다.

| ID | Given | When | Then |
|---|---|---|---|
| LOCK-6 | 재고(1:10). 주문이 재고를 읽은 뒤, 저장하기 전에 다른 트랜잭션이 재고를 1개 줄이고 커밋 | 1개짜리 주문 | 새 트랜잭션에서 다시 시도해 성공. 재고(1:8), 주문 1건 |
| LOCK-7 | LOCK-6과 같고 `max-attempts=1` | 1개짜리 주문 | `StockConflictException`. 재고(1:9), 주문 0건 |
| LOCK-8 | 시도 횟수를 다 씀 | `POST /orders`, `POST /orders/{id}/cancel` | 503, `detail`은 "주문이 몰려 처리하지 못했습니다. 잠시 후 다시 시도해 주세요." |

| ID | Given | When | Then |
|---|---|---|---|
| LOCK-9 | 이미 시작된 트랜잭션 안 | `place`, `cancel` 호출 | `IllegalTransactionStateException`. 바깥 트랜잭션에 묶이면 재시도가 새 트랜잭션에서 돌 수 없다. 세 방식 모두 같다 |
| LOCK-10 | 없는 방식 이름, `max-attempts=0` | 앱 시작 | 시작 실패 |

### LOCK-5와 CON-1의 검사 기준
조건부 업데이트는 엔티티를 거치지 않아서 Hibernate 엔티티 통계에 잡히지 않는다. 세 방식을 같은 자로 재려면 DB로 나간 SQL 중 `update stock` 문의 수를 센다(Hibernate `StatementInspector`).

## 설계 결정
- 재시도는 트랜잭션 바깥에서 한다. 같은 트랜잭션에서 다시 읽으면 REPEATABLE READ라 처음 본 값이 또 나온다.
- 재시도 사이에는 짧게, 매번 다른 시간만큼 쉰다. 같이 충돌한 요청이 같이 다시 오지 않게 하려고 한다.
- 횟수를 다 쓰면 409가 아니라 503으로 응답한다. 409는 재고 부족이라 다시 보내도 소용없고, 503은 잠시 뒤 다시 보내면 되는 경우다.
- 취소는 세 방식 모두 주문 행을 `FOR UPDATE`로 잠근다. 이번 비교 대상은 재고 행이고, 중복 취소를 막는 방법은 004에서 정한 대로 둔다.
- 세 방식 모두 재고를 productId 오름차순으로 바꾼다(데드락 방지).
- 조건부 업데이트
  - `Stock` 엔티티를 읽지 않는다. 읽어 두면 변경 감지가 같은 행에 UPDATE를 한 번 더 보낼 수 있다.
  - 주문을 먼저 INSERT하고 재고를 마지막에 줄인다. 인기 상품의 행 락을 커밋 직전에만 잡으려는 것이다. 대신 재고가 없을 때도 INSERT를 했다가 롤백한다.
  - 0행이 바뀌면 상품이 없는지 재고가 부족한지 구분하려고 한 번 더 조회한다.
  - 재고 부족 판정이 도메인이 아니라 SQL의 `WHERE`에 있다.
- `version` 컬럼은 낙관적 락에만 필요하지만 엔티티를 같이 쓰므로 다른 방식에서도 값이 올라간다.

## API 계약

### 스키마 (Flyway V2)
`stock`에 `version bigint not null default 0`을 추가한다.

### `com.omnistock.order.application.OrderService`
```java
public Long place(List<OrderLine> lines);
public void cancel(Long orderId);
```
- 시그니처, 사후 조건, 기존 예외는 003과 같다.
- 추가되는 예외: `com.omnistock.stock.application.StockConflictException`(`RuntimeException`). 낙관적 락에서 시도 횟수를 다 썼을 때.
- 트랜잭션 안에서 부르면 `org.springframework.transaction.IllegalTransactionStateException`.

## 테스트 검증 기록
구현을 일부러 망가뜨려 테스트가 실패하는지 봤다(2026-12-24).

| 망가뜨린 것 | 실패한 테스트 |
|---|---|
| 조건부: productId 정렬 제거 | LOCK-4 |
| 조건부: `quantity >= ?` 제거 | LOCK-1, LOCK-2, LOCK-3, SVC-2 |
| 조건부: 이미 취소된 주문 검사 무시 | SVC-5 |
| 낙관적: 재시도 0회 | LOCK-4, LOCK-6 |
| 낙관적: `@Version` 제거 | LOCK-1, LOCK-4, LOCK-6 |
| 비관적: `FOR UPDATE` 제거 | LOCK-1, LOCK-4 |
| 공통: 트랜잭션 안 호출 금지(`NEVER`) 제거 | LOCK-9 |

## 범위 밖
- 처리량과 지연 비교, 재시도 횟수 집계, ADR-002. 다음 PR에서 한다.
- 락 대기 시간 제한과 초과 시 응답.
- 재고 복원 때 int 범위를 넘는 경우(#5).
