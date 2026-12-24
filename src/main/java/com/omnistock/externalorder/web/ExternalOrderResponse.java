package com.omnistock.externalorder.web;

import com.omnistock.externalorder.domain.ExternalOrder;
import com.omnistock.externalorder.domain.ExternalOrderStatus;
import com.omnistock.externalorder.domain.Mall;

import java.time.Instant;
import java.util.List;

public record ExternalOrderResponse(
        Long externalOrderId,
        Mall mall,
        String externalOrderNo,
        ExternalOrderStatus status,
        Long orderId,
        Instant receivedAt,
        List<Line> lines) {

    public record Line(String itemNo, String option, String itemName, int quantity) {
    }

    public static ExternalOrderResponse from(ExternalOrder order) {
        List<Line> lines = order.lines().stream()
                .map(line -> new Line(line.itemNo(), line.option(), line.itemName(), line.quantity()))
                .toList();

        return new ExternalOrderResponse(
                order.id(), order.mall(), order.externalOrderNo(), order.status(), order.orderId(),
                order.receivedAt(), lines);
    }
}
