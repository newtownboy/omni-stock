package com.omnistock.order.application;

import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "omni-stock.stock-lock.strategy=pessimistic")
class OrderConcurrencyPessimisticTest extends OrderConcurrencyTest {
}
