package com.omnistock.order.application;

import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "omni-stock.stock-lock.strategy=conditional")
class OrderConcurrencyConditionalTest extends OrderConcurrencyTest {
}
