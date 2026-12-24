package com.omnistock.order.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.omnistock.order.domain.OrderLine;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;

/**
 * 스펙: docs/specs/004-concurrency.md, docs/specs/006-stock-lock-strategy.md (LOCK-1)
 * 측정 조건: MySQL 8.4(Testcontainers), REPEATABLE READ, HikariCP 기본 풀 10개.
 * CON-1은 DB로 나간 재고 UPDATE 문의 수를 StatementInspector로 센다. 세 방식을 같은 기준으로 재려는 것이다.
 * 재고 락 방식별 하위 클래스가 실행한다.
 */
abstract class OrderConcurrencyTest extends StockLockTestBase {

    @RepeatedTest(5)
    @DisplayName("LOCK-1, CON-1: 같은 주문을 동시에 두 번 취소해도 재고는 한 번만 복원된다")
    void cancelConcurrently() throws InterruptedException {
        db.insertStock(1L, 10);
        Long orderA = orderService.place(List.of(new OrderLine(1L, 3)));
        orderService.place(List.of(new OrderLine(1L, 2)));
        // 재고(1:5)

        sql.clear();

        Result result = runConcurrently(2, i -> orderService.cancel(orderA));

        int stockUpdates = sql.stockUpdates().size();
        int stock = db.stockQuantity(1L);
        System.out.printf("[CON-1] 성공=%d, 실패=%s, 재고 UPDATE=%d, 최종 재고(1)=%d, 주문A 상태=%s%n",
                result.success(), result.failures(), stockUpdates, stock, db.orderStatus(orderA));
        // 최종 재고만 보면 이중 복원이 lost update에 가려진다. 재고 UPDATE가 몇 번 실행됐는지 센다.
        assertThat(stockUpdates).as("재고 복원 횟수").isEqualTo(1);
        assertThat(result.success()).as("중복 취소도 멱등하게 성공").isEqualTo(2);
        assertThat(stock).isEqualTo(8);
        assertThat(db.orderStatus(orderA)).isEqualTo("CANCELED");
    }

    @RepeatedTest(5)
    @DisplayName("LOCK-1, CON-3: 주문 취소와 같은 상품의 새 주문이 동시에 와도 재고 변경이 사라지지 않는다")
    void cancelAndPlaceConcurrently() throws InterruptedException {
        db.insertStock(1L, 10);
        Long orderA = orderService.place(List.of(new OrderLine(1L, 3)));
        // 재고(1:7). 주문A 취소 1건과 1개짜리 새 주문 5건을 동시에

        Result result = runConcurrently(6, i -> {
            if (i == 0) {
                orderService.cancel(orderA);
            } else {
                orderService.place(List.of(new OrderLine(1L, 1)));
            }
        });

        int stock = db.stockQuantity(1L);
        System.out.printf("[CON-3] 성공=%d, 실패=%s, 최종 재고(1)=%d, 주문A 상태=%s%n",
                result.success(), result.failures(), stock, db.orderStatus(orderA));
        assertThat(result.success()).isEqualTo(6);
        assertThat(db.orderStatus(orderA)).isEqualTo("CANCELED");
        // 10 - 3 + 3 - 5
        assertThat(stock).isEqualTo(5);
    }

    @RepeatedTest(3)
    @DisplayName("LOCK-1, CON-2: 재고 10개에 1개씩 100건을 동시에 주문하면 10건만 성공하고 초과 판매가 없다")
    void placeConcurrently() throws InterruptedException {
        db.insertStock(1L, 10);

        Result result = runConcurrently(100, i -> orderService.place(List.of(new OrderLine(1L, 1))));

        int stock = db.stockQuantity(1L);
        int orders = db.orderCount();
        System.out.printf("[CON-2] 성공=%d, 실패=%s, 최종 재고=%d, 저장된 주문=%d, 초과 판매=%d%n",
                result.success(), result.failures(), stock, orders, Math.max(0, orders - 10));
        assertThat(result.success()).isEqualTo(10);
        assertThat(orders).isEqualTo(10);
        assertThat(stock).isZero();
    }
}
