package com.omnistock.order.web;

import com.omnistock.order.application.OrderService;
import com.omnistock.order.domain.OrderLine;
import com.omnistock.order.domain.OrderStatus;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/orders")
public class OrderController {
    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    public ResponseEntity<PlaceOrderResponse> place(@Valid @RequestBody PlaceOrderRequest request) {
        List<OrderLine> orderLines = request.toOrderLines();

        Long orderId = orderService.place(orderLines);

        return ResponseEntity.status(HttpStatus.CREATED).body(new PlaceOrderResponse(orderId));
    }

    @PostMapping("/{orderId}/cancel")
    public CancelOrderResponse cancel(@PathVariable Long orderId) {
        orderService.cancel(orderId);

        return new CancelOrderResponse(orderId, OrderStatus.CANCELED);
    }
}
