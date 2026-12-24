package com.omnistock.order.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "omni-stock.stock-lock.strategy=pessimistic")
class StockLockPessimisticTest extends StockLockTest {

    @Override
    void assertStrategySql(List<String> stockSelects, String stockUpdate) {
        assertThat(stockSelects).isNotEmpty().allSatisfy(select -> assertThat(select).contains("forupdate"));
    }
}
