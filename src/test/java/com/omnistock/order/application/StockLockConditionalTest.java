package com.omnistock.order.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "omni-stock.stock-lock.strategy=conditional")
class StockLockConditionalTest extends StockLockTest {

    @Override
    void assertStrategySql(List<String> stockSelects, String stockUpdate) {
        // 재고 엔티티를 읽지 않고 UPDATE의 조건으로 수량을 검사한다.
        assertThat(stockSelects).isEmpty();
        assertThat(stockUpdate).contains("quantity>=");
    }
}
