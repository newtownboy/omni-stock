package com.omnistock.order.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.omnistock.order.domain.InvalidOrderException;
import com.omnistock.order.domain.OrderLine;
import com.omnistock.stock.domain.InsufficientStockException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 스펙: docs/specs/006-stock-lock-strategy.md (세 방식에 공통인 LOCK-2~5, 9)
 * LOCK-1은 OrderConcurrencyTest에 있다. 재고 락 방식별 하위 클래스가 실행한다.
 */
abstract class StockLockTest extends StockLockTestBase {

    @Autowired
    TransactionTemplate tx;

    @ParameterizedTest(name = "라인 순서 뒤집기 = {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("LOCK-2: 한 상품이라도 재고가 부족하면 라인 순서와 상관없이 아무것도 커밋되지 않는다")
    void placeWithInsufficientStock(boolean reversed) {
        db.insertStock(1L, 10);
        db.insertStock(2L, 1);
        List<OrderLine> lines = lines(reversed, new OrderLine(1L, 3), new OrderLine(2L, 2));

        assertThatThrownBy(() -> orderService.place(lines))
                .isInstanceOf(InsufficientStockException.class);
        assertThat(db.stockQuantity(1L)).isEqualTo(10);
        assertThat(db.stockQuantity(2L)).isEqualTo(1);
        assertThat(db.orderCount()).isZero();
    }

    @ParameterizedTest(name = "라인 순서 뒤집기 = {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("LOCK-3: 수량 부족과 없는 상품이 같이 있으면 라인 순서와 상관없이 InvalidOrderException이 먼저다")
    void placeWithInsufficientAndMissingStock(boolean reversed) {
        db.insertStock(1L, 1);
        List<OrderLine> lines = lines(reversed, new OrderLine(1L, 5), new OrderLine(2L, 1));

        assertThatThrownBy(() -> orderService.place(lines))
                .isInstanceOf(InvalidOrderException.class);
        assertThat(db.stockQuantity(1L)).isEqualTo(1);
        assertThat(db.orderCount()).isZero();
    }

    @Test
    @DisplayName("LOCK-4: 라인 순서가 서로 반대인 주문 40건이 동시에 와도 데드락 없이 모두 성공한다")
    void placeInOppositeOrderConcurrently() throws InterruptedException {
        db.insertStock(1L, 1000);
        db.insertStock(2L, 1000);

        Result result = runConcurrently(40, i ->
                orderService.place(lines(i % 2 == 1, new OrderLine(1L, 1), new OrderLine(2L, 1))));

        assertThat(result.failures()).isEmpty();
        assertThat(result.success()).isEqualTo(40);
        assertThat(db.orderCount()).isEqualTo(40);
        assertThat(db.stockQuantity(1L)).isEqualTo(960);
        assertThat(db.stockQuantity(2L)).isEqualTo(960);
    }

    @Test
    @DisplayName("LOCK-5: 주문과 취소에서 재고 UPDATE 문은 각각 상품마다 한 번만 실행된다")
    void updateStockOncePerProduct() {
        db.insertStock(1L, 10);
        db.insertStock(2L, 10);

        Long orderId = orderService.place(List.of(new OrderLine(1L, 3), new OrderLine(2L, 2)));

        // 두 상품이 다 바뀌었고 UPDATE가 2번이면 상품마다 한 번이다.
        assertThat(sql.stockUpdates()).as("주문의 재고 UPDATE").hasSize(2);
        assertThat(db.stockQuantity(1L)).isEqualTo(7);
        assertThat(db.stockQuantity(2L)).isEqualTo(8);

        sql.clear();
        orderService.cancel(orderId);

        assertThat(sql.stockUpdates()).as("취소의 재고 UPDATE").hasSize(2);
        assertThat(db.stockQuantity(1L)).isEqualTo(10);
        assertThat(db.stockQuantity(2L)).isEqualTo(10);
    }

    @Test
    @DisplayName("LOCK-9: 이미 시작된 트랜잭션 안에서 주문하면 IllegalTransactionStateException이고 아무것도 바뀌지 않는다")
    void placeInsideTransaction() {
        db.insertStock(1L, 10);

        tx.executeWithoutResult(status ->
                assertThatThrownBy(() -> orderService.place(List.of(new OrderLine(1L, 3))))
                        .isInstanceOf(IllegalTransactionStateException.class));

        assertThat(db.stockQuantity(1L)).isEqualTo(10);
        assertThat(db.orderCount()).isZero();
    }

    @Test
    @DisplayName("LOCK-9: 이미 시작된 트랜잭션 안에서 취소하면 IllegalTransactionStateException이고 아무것도 바뀌지 않는다")
    void cancelInsideTransaction() {
        db.insertStock(1L, 10);
        Long orderId = orderService.place(List.of(new OrderLine(1L, 3)));

        tx.executeWithoutResult(status ->
                assertThatThrownBy(() -> orderService.cancel(orderId))
                        .isInstanceOf(IllegalTransactionStateException.class));

        assertThat(db.orderStatus(orderId)).isEqualTo("CREATED");
        assertThat(db.stockQuantity(1L)).isEqualTo(7);
    }

    @Test
    @DisplayName("LOCK-1: 설정한 방식의 SQL로 재고를 바꾼다")
    void useConfiguredStrategy() {
        db.insertStock(1L, 10);

        orderService.place(List.of(new OrderLine(1L, 3)));

        List<String> updates = sql.stockUpdates().stream().map(StockLockTest::withoutSpaces).toList();
        List<String> selects = sql.stockSelects().stream().map(StockLockTest::withoutSpaces).toList();
        assertThat(updates).hasSize(1);
        assertStrategySql(selects, updates.getFirst());
    }

    /** 설정이 무시돼도 공통 규칙은 통과하므로, 스펙의 "세 방식" 표대로 SQL이 나갔는지 본다. SQL에는 공백이 없다. */
    abstract void assertStrategySql(List<String> stockSelects, String stockUpdate);

    private static String withoutSpaces(String sql) {
        return sql.replaceAll("\\s", "");
    }

    private static List<OrderLine> lines(boolean reversed, OrderLine first, OrderLine second) {
        return reversed ? List.of(second, first) : List.of(first, second);
    }
}
