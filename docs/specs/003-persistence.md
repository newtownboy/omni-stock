# 003. 재고·주문 저장과 주문 서비스

- 상태: 초안
- 관련 이슈: #8

## 목적
001, 002의 도메인을 MySQL에 저장하고, 주문 생성·취소를 트랜잭션 하나로 묶는다.
이 스펙은 단일 요청 기준의 저장과 트랜잭션만 다룬다. 동시 요청은 004에서 다룬다.

## 용어
- 주문 서비스: 저장소에서 재고와 주문을 꺼내 도메인을 호출하고, 트랜잭션 경계를 잡는 클래스(`OrderService`).
- 변경 감지: 트랜잭션 안에서 조회한 엔티티의 필드가 바뀌면, 커밋할 때 JPA가 UPDATE를 보내는 것. 재고 차감·복원은 이걸로 저장한다.

## 테이블 (Flyway `V1__create_stock_and_orders.sql`)
| 테이블 | 컬럼 | 제약 |
|---|---|---|
| `stock` | `product_id` bigint, `quantity` int | PK `product_id`, `quantity >= 0` |
| `orders` | `id` bigint auto_increment, `status` varchar(20) | PK `id` |
| `order_line` | `order_id`, `line_no` int, `product_id`, `quantity` int | PK `(order_id, line_no)`, UNIQUE `(order_id, product_id)`, FK `order_id`, `quantity >= 1` |

- `orders`로 쓴 이유: `order`는 MySQL 예약어라서.
- `line_no`는 라인 순서를 보존하려고 둔다. 순서 컬럼이 없으면 다시 읽을 때 순서가 보장되지 않는다(SVC-7).
- 스키마는 Flyway만 만든다. Hibernate는 `ddl-auto=validate`로 매핑과 스키마가 맞는지만 검사한다.

## 규칙 (인수 조건)
아래에서 `재고(1:10)`은 상품 1의 재고가 10개라는 뜻이다. 상태 확인은 JPA를 거치지 않고 SQL로 직접 읽는다.

### 도메인 추가
| ID | Given | When | Then |
|---|---|---|---|
| ORD-12 | 재고(1:10), 재고(1:5) 두 개를 넘김 | [상품1 3개] 주문 생성 | `IllegalArgumentException`, 두 재고 모두 그대로 |

### 주문 서비스
| ID | Given | When | Then |
|---|---|---|---|
| SVC-1 | DB에 재고(1:10), 재고(2:5) | `place([상품1 3개, 상품2 2개])` | 주문 ID 반환. DB에 주문 CREATED, 라인 2개, 재고(1:7), 재고(2:3) |
| SVC-2 | DB에 재고(1:10), 재고(2:1) | `place([상품1 3개, 상품2 2개])` | `IllegalStateException`. DB의 재고 그대로, 주문 0건 |
| SVC-3 | DB에 재고(1:10)만 있음 | `place([상품1 3개, 상품2 1개])` | `IllegalArgumentException`. DB의 재고 그대로, 주문 0건 |
| SVC-4 | SVC-1로 만든 주문 | `cancel(주문 ID)` | DB에 주문 CANCELED, 재고(1:10), 재고(2:5) |
| SVC-5 | SVC-4로 취소된 주문 | `cancel(주문 ID)` 한 번 더 | 예외 없음. DB 재고(1:10), 재고(2:5) 그대로 |
| SVC-6 | - | 없는 주문 ID로 `cancel` | `NoSuchElementException` |
| SVC-7 | DB에 재고(1:10), 재고(2:5) | `place([상품2 1개, 상품1 1개])` | DB의 라인이 상품2, 상품1 순서로 저장됨 |
| SVC-8 | SVC-1처럼 저장한 주문 | DB에서 다시 읽은 주문의 `lines()`에 라인 추가 시도 | `UnsupportedOperationException`, DB의 라인 그대로. Hibernate가 `lines`를 자기 리스트로 바꿔 끼워도 ORD-11이 지켜져야 한다 |

### 스키마
| ID | Given | When | Then |
|---|---|---|---|
| DB-1 | `stock`에 상품1 행이 있음 | 상품1 행을 하나 더 INSERT | `DuplicateKeyException` |
| DB-2 | `stock`에 재고(1:0) | 수량을 -1로 UPDATE | `ck_stock_quantity` 위반으로 실패. MySQL CHECK 위반(3819)은 Spring이 분류하지 못해 `UncategorizedSQLException`으로 나온다 |

## 설계 결정
- 도메인 클래스에 JPA 애노테이션을 바로 붙인다. 이유와 대안은 `docs/adr/001-jpa-mapping-on-domain.md`.
- 같은 상품의 재고가 두 개 들어오는 경우(002에서 남긴 숙제)는 두 곳에서 막는다.
  - DB: `stock`의 PK를 `product_id`로 둬서 같은 상품 재고 행이 두 개 생길 수 없다(DB-1).
  - 도메인: `Order`는 DB 밖에서도 쓰이므로 스스로 막는다. 지금은 `Collectors.toMap`이 `IllegalStateException`을 던지는데, 이건 "재고 부족"과 같은 타입이라 API에서 409로 잘못 나간다. 호출자의 잘못이니 `IllegalArgumentException`으로 바꾼다(ORD-12).
- 재고 차감·복원은 변경 감지로 저장한다. 서비스는 `Stock`을 따로 `save`하지 않는다.
- 트랜잭션 경계는 `OrderService`의 public 메서드다. 도메인 예외(unchecked)가 나면 전부 롤백된다. 도메인이 "전부 검사 → 전부 변경"을 지키므로 롤백할 일은 원래 없지만, 롤백이 마지막 안전장치가 된다.
- 없는 주문 ID는 `NoSuchElementException`. 잘못된 값(400), 재고 부족(409)과 구분해 나중에 404로 내보낸다.
- 저장소 인터페이스(Spring Data)는 Spring에 의존하므로 도메인 패키지에 두지 않고 `..infrastructure`에 둔다.
- 통합 테스트는 Testcontainers(MySQL 8.4)로 실제 DB에서 돈다. 테스트 클래스에 `@Transactional`을 붙이지 않는다. 실제로 커밋된 상태를 봐야 하고, 004의 동시성 테스트도 같은 방식을 쓴다.

## API 계약

### 도메인 변경 (`com.omnistock.stock.domain`, `com.omnistock.order.domain`)
도메인은 `jakarta.persistence`만 import할 수 있다. Spring, Hibernate는 ArchUnit이 막는다.

| 클래스 | 변경 |
|---|---|
| `Stock` | `@Entity @Table(name = "stock")`, `productId`에 `@Id`(직접 넣는 값, 자동 생성 아님), `protected Stock()` 추가 |
| `OrderLine` | `@Embeddable` 추가. record 그대로 둔다 |
| `Order` | `@Entity @Table(name = "orders")`, `protected Order()` 추가 |
| | `@Id @GeneratedValue(strategy = IDENTITY) private Long id`, `public Long id()` 추가. 저장 전에는 `null` |
| | `status`에 `@Enumerated(EnumType.STRING)` |
| | `lines`: `@ElementCollection`, `@CollectionTable(name = "order_line", joinColumns = @JoinColumn(name = "order_id"))`, `@OrderColumn(name = "line_no")`. `final`을 빼고 `ArrayList`로 복사해 보관 |
| | `lines()`는 수정할 수 없는 리스트를 반환한다 (ORD-11 유지) |
| | ORD-12: `stocks`에 같은 `productId`가 두 개 이상이면 `IllegalArgumentException`. `place`, `cancel` 모두 |

`place` 검사 순서: 빈 라인 → 중복 라인 → 재고 목록 중복 → 재고 찾기 → 재고 부족 → 전부 차감 → 주문 생성

### 저장소 (`com.omnistock.stock.infrastructure`, `com.omnistock.order.infrastructure`)
- `public interface StockRepository extends JpaRepository<Stock, Long>`
- `public interface OrderRepository extends JpaRepository<Order, Long>`

### `com.omnistock.order.application.OrderService` (`@Service`)
생성자: `public OrderService(OrderRepository orderRepository, StockRepository stockRepository)`

#### `@Transactional public Long place(List<OrderLine> lines)`
| 구분 | 내용 |
|---|---|
| 흐름 | 라인의 `productId`로 재고 조회(`findAllById`) → `Order.place` → `orderRepository.save` → 주문 ID 반환 |
| 사후 조건 | 커밋되면 주문·라인이 저장되고 재고가 줄어 있다 (SVC-1, SVC-7) |
| 예외 | 도메인 예외를 그대로 던진다. 어떤 변경도 커밋되지 않는다 (SVC-2, SVC-3) |

#### `@Transactional public void cancel(Long orderId)`
| 구분 | 내용 |
|---|---|
| 흐름 | `orderRepository.findById` → 라인의 `productId`로 재고 조회 → `order.cancel` |
| 사후 조건 | 커밋되면 주문이 CANCELED, 재고가 복원돼 있다 (SVC-4). 이미 취소된 주문이면 바뀌는 게 없다 (SVC-5) |
| 예외 | 주문이 없음 → `NoSuchElementException` (SVC-6) |

### 구현 제약
- 서비스에 도메인 규칙(재고 부족 판정, 중복 취소 판정)을 다시 쓰지 않는다. 도메인을 호출만 한다.
- `Stock`을 `save`로 저장하지 않는다(변경 감지).

## 범위 밖
- 동시 취소, 동시 주문(004)
- REST API와 예외 → HTTP 상태 변환
- 재고 등록·입고 API (테스트는 SQL로 재고를 넣는다)
