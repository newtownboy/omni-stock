package com.omnistock.order.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.omnistock.order.domain.OrderLine;
import com.omnistock.stock.application.StockConflictException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.test.context.TestPropertySource;

/**
 * 스펙: docs/specs/006-stock-lock-strategy.md (LOCK-7)
 * max-attempts가 달라 컨텍스트가 하나 더 뜬다. 이 설정이 필요한 테스트만 여기 둔다.
 */
@TestPropertySource(properties = {
        "omni-stock.stock-lock.strategy=optimistic",
        "omni-stock.stock-lock.max-attempts=1"
})
class StockLockMaxAttemptsTest extends StockLockTestBase {

    @Test
    @Timeout(30)
    @DisplayName("LOCK-7: 시도 횟수를 다 쓰면 StockConflictException이 나고 주문은 커밋되지 않는다")
    void failWhenAttemptsAreExhausted() {
        db.insertStock(1L, 10);
        conflictOnFirstStockUpdate(1L);

        assertThatThrownBy(() -> orderService.place(List.of(new OrderLine(1L, 1))))
                .isInstanceOf(StockConflictException.class);

        assertThat(sql.stockUpdates()).as("주문이 보낸 재고 UPDATE").hasSize(1);
        // 다른 트랜잭션이 줄인 1개만 반영된다.
        assertThat(db.stockQuantity(1L)).isEqualTo(9);
        assertThat(db.orderCount()).isZero();
    }
}
