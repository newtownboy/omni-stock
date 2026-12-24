package com.omnistock.order.application;

import com.omnistock.order.domain.Order;
import com.omnistock.order.domain.OrderLine;
import com.omnistock.order.infrastructure.OrderRepository;
import com.omnistock.stock.domain.Stock;

import java.util.Collection;
import java.util.List;
import java.util.function.Function;

/**
 * 재고를 엔티티로 읽어 도메인이 계산하고 변경 감지로 저장한다.
 * 비관적 락과 낙관적 락은 읽을 때 행을 잠그는지만 다르다.
 * {@code Stock}의 {@code @Version} 검사는 두 방식에 다 걸리지만, 비관적 락에서는 이미 잠근 행이라 충돌하지 않는다.
 */
class EntityStockChange implements StockChangeStrategy {

    private final OrderRepository orderRepository;
    private final Function<Collection<Long>, List<Stock>> loadStocks;

    EntityStockChange(OrderRepository orderRepository, Function<Collection<Long>, List<Stock>> loadStocks) {
        this.orderRepository = orderRepository;
        this.loadStocks = loadStocks;
    }

    @Override
    public Order place(List<OrderLine> lines) {
        Order order = Order.place(lines, loadStocks.apply(productIds(lines)));

        return orderRepository.save(order);
    }

    @Override
    public void cancel(Order order) {
        order.cancel(loadStocks.apply(productIds(order.lines())));
    }

    private static List<Long> productIds(List<OrderLine> lines) {
        return lines.stream()
                .map(OrderLine::productId)
                .toList();
    }
}
