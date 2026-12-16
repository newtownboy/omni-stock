package com.omnistock.order.web;

import com.omnistock.order.domain.OrderLine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

public record PlaceOrderRequest(@NotEmpty @Size(max = 100) List<@NotNull @Valid Line> lines) {

    public record Line(@NotNull Long productId, @NotNull @Positive Integer quantity) {
    }

    public List<OrderLine> toOrderLines() {
        return lines.stream()
                .map(line -> new OrderLine(line.productId(), line.quantity()))
                .toList();
    }
}
