package com.omnistock.order.application;

import com.omnistock.order.domain.InvalidOrderException;
import com.omnistock.order.domain.Order;
import com.omnistock.order.domain.OrderLine;
import com.omnistock.order.infrastructure.OrderRepository;
import com.omnistock.stock.domain.InsufficientStockException;
import com.omnistock.stock.infrastructure.StockRepository;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 조건을 붙인 UPDATE로 재고를 바꾼다.
 * {@code Stock} 엔티티는 읽지 않는다. 읽어 두면 변경 감지가 같은 행을 한 번 더 바꿀 수 있다.
 */
class ConditionalStockChange implements StockChangeStrategy {

    private final OrderRepository orderRepository;
    private final StockRepository stockRepository;

    ConditionalStockChange(OrderRepository orderRepository, StockRepository stockRepository) {
        this.orderRepository = orderRepository;
        this.stockRepository = stockRepository;
    }

    @Override
    public Order place(List<OrderLine> lines) {
        // INSERT를 먼저 보내고 재고를 마지막에 줄인다. 재고 행 락을 커밋 직전에만 잡는다
        Order order = orderRepository.saveAndFlush(Order.create(lines));

        for (OrderLine line : sortedByProductId(lines)) {
            if (stockRepository.decreaseIfEnough(line.productId(), line.quantity()) == 0) {
                throw rejection(lines, line);
            }
        }

        return order;
    }

    @Override
    public void cancel(Order order) {
        if (!order.markCanceled()) {
            return;
        }

        for (OrderLine line : sortedByProductId(order.lines())) {
            if (stockRepository.increase(line.productId(), line.quantity()) == 0) {
                throw productNotFound(line.productId());
            }
        }
    }

    /** 0행이 바뀐 이유를 가른다. 없는 상품이 하나라도 있으면 재고 부족보다 먼저 알린다. */
    private RuntimeException rejection(List<OrderLine> lines, OrderLine failed) {
        Set<Long> existing = new HashSet<>(stockRepository.findExistingProductIds(
                lines.stream().map(OrderLine::productId).toList()));

        return lines.stream()
                .map(OrderLine::productId)
                .filter(productId -> !existing.contains(productId))
                .findFirst()
                .<RuntimeException>map(ConditionalStockChange::productNotFound)
                .orElseGet(() -> new InsufficientStockException(
                        "재고가 부족합니다. productId=" + failed.productId() + ", 요청 수량=" + failed.quantity()));
    }

    private static InvalidOrderException productNotFound(long productId) {
        return new InvalidOrderException("존재하지 않는 상품입니다. productId=" + productId);
    }

    /** 주문마다 같은 순서로 행을 잠가야 데드락이 생기지 않는다. */
    private static List<OrderLine> sortedByProductId(List<OrderLine> lines) {
        return lines.stream()
                .sorted(Comparator.comparingLong(OrderLine::productId))
                .toList();
    }
}
