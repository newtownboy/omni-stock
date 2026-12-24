package com.omnistock.order.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.omnistock.order.domain.OrderLine;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "omni-stock.stock-lock.strategy=optimistic")
class StockLockOptimisticTest extends StockLockTest {

    @Override
    void assertStrategySql(List<String> stockSelects, String stockUpdate) {
        assertThat(stockSelects).isNotEmpty()
                .allSatisfy(select -> assertThat(select).doesNotContain("forupdate", "forshare"));
        assertThat(stockUpdate.substring(stockUpdate.indexOf("where"))).contains("version=?");
    }

    @Test
    @Timeout(30)
    @DisplayName("LOCK-6: 재고를 읽은 뒤 다른 트랜잭션이 먼저 커밋하면 새 트랜잭션에서 다시 시도해 성공한다")
    void retryAfterConflict() {
        db.insertStock(1L, 10);
        conflictOnFirstStockUpdate(1L);

        Long orderId = orderService.place(List.of(new OrderLine(1L, 1)));

        // 2번이면 첫 UPDATE가 충돌했고 다시 시도했다는 뜻이다.
        assertThat(sql.stockUpdates()).as("주문이 보낸 재고 UPDATE").hasSize(2);
        assertThat(db.stockQuantity(1L)).isEqualTo(8);
        assertThat(db.orderCount()).isEqualTo(1);
        assertThat(db.orderStatus(orderId)).isEqualTo("CREATED");
    }
}
