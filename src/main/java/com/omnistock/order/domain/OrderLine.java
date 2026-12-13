package com.omnistock.order.domain;

import jakarta.persistence.Embeddable;

@Embeddable
public record OrderLine(long productId, int quantity) {
    public OrderLine {
        if (quantity <= 0) {
            throw new IllegalArgumentException("주문 수량은 1 이상이어야 합니다.");
        }
    }
}