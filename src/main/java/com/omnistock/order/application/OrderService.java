package com.omnistock.order.application;

import com.omnistock.order.domain.Order;
import com.omnistock.order.domain.OrderLine;
import com.omnistock.order.infrastructure.OrderRepository;
import com.omnistock.stock.domain.Stock;
import com.omnistock.stock.infrastructure.StockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.NoSuchElementException;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final StockRepository stockRepository;

    public OrderService(OrderRepository orderRepository, StockRepository stockRepository) {
        this.orderRepository = orderRepository;
        this.stockRepository = stockRepository;
    }

    @Transactional
    public Long place(List<OrderLine> lines) {
        List<Long> productIds = lines.stream()
                .map(OrderLine::productId)
                .toList();

        List<Stock> stocks = stockRepository.findAllForUpdate(productIds);

        Order order = Order.place(lines, stocks);

        orderRepository.save(order);

        return order.id();
    }

    @Transactional
    public void cancel(Long orderId) {
        Order order = orderRepository.findForUpdateById(orderId)
                .orElseThrow(() -> new NoSuchElementException("주문이 존재하지 않습니다. orderId=" + orderId));

        List<OrderLine> lines = order.lines();

        List<Long> productIds = lines.stream()
                .map(OrderLine::productId)
                .toList();

        List<Stock> stocks = stockRepository.findAllForUpdate(productIds);

        order.cancel(stocks);
    }
}
