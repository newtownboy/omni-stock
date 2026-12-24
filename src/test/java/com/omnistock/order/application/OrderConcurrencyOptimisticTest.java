package com.omnistock.order.application;

import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "omni-stock.stock-lock.strategy=optimistic")
class OrderConcurrencyOptimisticTest extends OrderConcurrencyTest {
}
