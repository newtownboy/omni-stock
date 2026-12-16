package com.omnistock.order.web;

import com.omnistock.order.domain.OrderStatus;

public record CancelOrderResponse(Long orderId, OrderStatus status) {
}
