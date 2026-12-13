# 004. 동시 주문과 동시 취소

- 상태: 초안 (레드 재현까지)

## 목적
003까지는 요청이 하나씩 온다고 가정했다. 같은 재고나 같은 주문에 요청이 동시에 와도 초과 판매와 이중 복원이 없어야 한다.

## 규칙
| ID | Given | When | Then |
|---|---|---|---|
| CON-1 | 재고(1:10)에서 주문A 3개, 주문B 2개 (재고 1:5) | 주문A 취소를 2개 스레드에서 동시에 | 재고(1:8). 복원은 한 번만 일어난다 |
| CON-2 | 재고(1:10) | 1개짜리 주문 100건을 동시에 | 성공 10건, 저장된 주문 10건, 재고 0 |

## 레드 재현 (락 없음, 2026-12-13)
측정 조건: MySQL 8.4(Testcontainers), REPEATABLE READ, HikariCP 기본 풀 10개, 스레드 풀 = 요청 수, CountDownLatch로 동시 시작.

- CON-2 (3회 반복): 3회 모두 성공 100, 실패 0, 저장된 주문 100, 최종 재고 0. 초과 판매 90건.
  - 최종 재고만 보면 0이라 정상처럼 보인다. 커넥션 10개가 같은 값을 읽고 같은 값을 써서(lost update) 10건이 1개만 줄였고, 그게 10번 반복됐다.
- CON-1 (5회 반복): 5회 모두 최종 재고 8로 통과. 하지만 SQL 로그를 세면 `update orders` 10번, `update stock` 20번(주문 10 + 취소 10)이라 두 취소가 모두 복원했다.
  - 두 트랜잭션이 같은 스냅샷(재고 5)을 읽고 둘 다 `quantity = 8`을 써서 이중 복원이 lost update에 가려졌다.
  - 재고 갱신만 `quantity = quantity + ?`로 고치면 이중 복원이 드러난다(재고 11). 취소는 재고가 아니라 주문 상태로 막아야 한다.

## 해결 후보 (다음에 정함)
- 조건부 업데이트: `UPDATE orders SET status='CANCELED' WHERE id=? AND status='CREATED'`의 바뀐 행 수, `UPDATE stock SET quantity = quantity - ? WHERE product_id=? AND quantity >= ?`
- 비관적 락: `SELECT ... FOR UPDATE`, 여러 상품은 productId 순서로 잠가 데드락 방지
- 낙관적 락: `@Version`, 충돌 시 재시도 정책 필요

## 범위 밖
- 락 방식별 처리량(TPS) 비교. k6를 붙일 때 한다.
