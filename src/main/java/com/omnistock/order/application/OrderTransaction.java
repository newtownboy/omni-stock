package com.omnistock.order.application;

import com.omnistock.order.domain.Order;
import com.omnistock.order.domain.OrderLine;
import com.omnistock.order.infrastructure.OrderRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** 주문 한 건의 트랜잭션. 재시도할 때마다 {@link OrderService}가 새로 부른다. */
@Component
class OrderTransaction {

    private final OrderRepository orderRepository;
    private final StockChangeStrategy stockChange;

    OrderTransaction(OrderRepository orderRepository, StockChangeStrategy stockChange) {
        this.orderRepository = orderRepository;
        this.stockChange = stockChange;
    }

    @Transactional
    public Long place(List<OrderLine> lines) {
        return stockChange.place(lines).id();
    }

    @Transactional
    public void cancel(Long orderId) {
        Order order = orderRepository.findForUpdateById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("주문이 존재하지 않습니다. orderId=" + orderId));

        stockChange.cancel(order);
    }
}
