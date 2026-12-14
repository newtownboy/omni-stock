# 004. 동시 주문과 동시 취소

- 상태: 확정 (비관적 락)

## 목적
003까지는 요청이 하나씩 온다고 가정했다. 같은 재고나 같은 주문에 요청이 동시에 와도 초과 판매, 이중 복원, 재고 변경 유실이 없어야 한다.

## 규칙
| ID | Given | When | Then |
|---|---|---|---|
| CON-1 | 재고(1:10)에서 주문A 3개, 주문B 2개 (재고 1:5) | 주문A 취소를 2개 스레드에서 동시에 | 두 호출 모두 성공(중복 취소는 멱등). 재고 UPDATE는 1번만 실행되고 재고(1:8), 주문A CANCELED |
| CON-2 | 재고(1:10) | 1개짜리 주문 100건을 동시에 | 성공 10건, 저장된 주문 10건, 재고 0 |
| CON-3 | 재고(1:10)에서 주문A 3개 (재고 1:7) | 주문A 취소 1건과 1개짜리 새 주문 5건을 동시에 | 6건 모두 성공, 주문A CANCELED, 재고(1:5) |

### CON-1 검사 기준
최종 재고만 보면 이중 복원이 lost update에 가려져 통과한다. 그래서 취소 구간에서 실행된 재고 UPDATE 수를 Hibernate 통계(`generate_statistics`)로 세서 1이어야 한다.
통계는 실행된 문장 수라서 롤백된 UPDATE도 센다. 이 기준은 "두 번째 취소는 재고를 건드리지 않는다"는 뜻이다.

## 측정 기록
조건: MySQL 8.4(Testcontainers), REPEATABLE READ, HikariCP 기본 풀 10개, 스레드 풀 = 요청 수, CountDownLatch로 동시 시작.

### 락 없음 (2026-12-13, 2026-12-14)
- CON-2 (3회): 3회 모두 성공 100, 저장된 주문 100, 최종 재고 0. 초과 판매 90건.
  - 커넥션 10개가 같은 값을 읽고 같은 값을 써서(lost update) 10건이 1개만 줄였고, 그게 10번 반복됐다.
- CON-1, 최종 재고 기준 (5회): 5회 모두 재고 8로 통과. SQL을 세면 두 취소가 모두 복원했다.
  - 두 트랜잭션이 같은 스냅샷(재고 5)을 읽고 둘 다 `quantity = 8`을 써서 이중 복원이 가려졌다.
- CON-1, 재고 UPDATE 수 기준 (5회): 5회 모두 실패. 성공 2, 재고 UPDATE 2, 최종 재고 8.
- CON-3 (5회): 5회 모두 실패. 최종 재고 10, 10, 10, 10, 9 (기대 5). 취소가 읽은 7에 3을 더한 10을 써서 새 주문의 차감을 덮었다.

## 설계 결정
- 주문 행과 재고 행 모두 비관적 락(`SELECT ... FOR UPDATE`)으로 읽는다.
  - 주문: 두 번째 취소는 첫 번째 커밋까지 기다렸다가 CANCELED를 읽고, 도메인의 멱등 처리로 아무것도 안 바꾼다. 중복 취소 규칙(SVC-5)이 도메인 한 곳에 남는다. 같은 주문을 동시에 취소하는 일은 드물어서 락 대기 비용이 작다.
  - 재고: 재고 부족 판정도 도메인에 남는다. 다른 트랜잭션은 커밋된 최신 값을 읽는다(락을 거는 읽기는 스냅샷이 아니라 최신 값을 읽는다).
- 재고는 productId 오름차순으로 잠근다. 주문 A가 상품 1, 2를, 주문 B가 2, 1을 잠그면 데드락이 생기기 때문이다.
- 취소는 주문 → 재고 순서로 잠근다. 주문 생성은 재고만 잠그므로 순서가 엇갈리지 않는다.
- 검토한 대안
  - 조건부 업데이트(`UPDATE orders SET status='CANCELED' WHERE id=? AND status='CREATED'`): 락 대기가 없다. 대신 상태 전이 규칙이 SQL로 옮겨 가 도메인 검사와 중복되고, 변경 감지와 직접 UPDATE 두 경로가 섞인다.
  - 낙관적 락(`@Version`): 두 번째 취소가 충돌 예외로 실패한다. 멱등 성공으로 응답하려면 예외를 변환해야 한다. 재고처럼 한 행에 경합이 몰리면 재시도가 폭주한다.
- 재고 락 방식은 이번에 비관적 락을 기준선으로 넣는다. 처리량 비교(조건부 업데이트, 낙관적 락)와 ADR-002는 k6를 붙일 때 한다.

## API 계약

### `com.omnistock.order.infrastructure.OrderRepository`
```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
Optional<Order> findForUpdateById(Long id);
```
- `SELECT ... FROM orders WHERE id = ? FOR UPDATE`로 읽는다. 다른 트랜잭션이 이 행을 잠갔으면 커밋·롤백까지 기다린다.
- 쿼리 메서드 이름에서 `find`와 `By` 사이의 `ForUpdate`는 이름일 뿐이고, 락은 `@Lock`이 건다.
- 기본 `findById`에는 락을 걸지 않는다. 락이 필요 없는 조회까지 잠기지 않게 이름으로 구분한다.

### `com.omnistock.stock.infrastructure.StockRepository`
```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select s from Stock s where s.productId in :productIds order by s.productId")
List<Stock> findAllForUpdate(@Param("productIds") Collection<Long> productIds);
```
- productId 오름차순으로 잠근다(데드락 방지).
- 없는 productId는 결과에서 빠진다. 없는 상품 판정은 지금처럼 도메인(`Order.place`, `Order.cancel`)이 한다.

### `OrderService` 변경
| 메서드 | 바뀌는 것 |
|---|---|
| `place` | 재고 조회를 `findAllById` → `findAllForUpdate`로 |
| `cancel` | 주문 조회를 `findById` → `findForUpdateById`로, 재고 조회를 `findAllById` → `findAllForUpdate`로 |

- 사후 조건, 예외는 003과 같다.
- 도메인과 트랜잭션 경계는 바꾸지 않는다.

## 범위 밖
- 락 방식별 처리량(TPS), p99 비교와 ADR-002. k6를 붙일 때 한다.
- 락 대기 시간 제한(`innodb_lock_wait_timeout`, 기본 50초)과 대기 초과 시 응답. 인기 상품 경합을 측정할 때 정한다.
