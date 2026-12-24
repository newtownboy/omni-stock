package com.omnistock.externalorder.web;

import com.omnistock.externalorder.domain.ExternalOrder;
import com.omnistock.externalorder.domain.ExternalOrderStatus;

public record ReceiveExternalOrderResponse(Long externalOrderId, ExternalOrderStatus status, Long orderId) {

    public static ReceiveExternalOrderResponse from(ExternalOrder order) {
        return new ReceiveExternalOrderResponse(order.id(), order.status(), order.orderId());
    }
}
