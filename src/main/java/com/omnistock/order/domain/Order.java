package com.omnistock.order.domain;

import com.omnistock.stock.domain.Stock;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

public class Order {
    private List<OrderLine> lines = new ArrayList<>();
    private OrderStatus status;

    private Order(List<OrderLine> lines, OrderStatus status) {
        this.lines = List.copyOf(lines);
        this.status = status;
    }

    public static Order place(List<OrderLine> lines, List<Stock> stocks) {
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("라인은 비어있을 수 없습니다.");
        }

        Set<Long> seenIds = new HashSet<>();
        boolean isProductIdDuplicated = lines.stream()
                .anyMatch(line -> !seenIds.add(line.productId()));

        if (isProductIdDuplicated) {
            throw new IllegalArgumentException("같은 productId 라인이 두 개 이상입니다.");
        }

        Map<Long, Stock> found = findStocks(lines, stocks);

        for (OrderLine line : lines) {
            if (found.get(line.productId()).quantity() < line.quantity()) {
                throw new IllegalStateException("재고가 부족합니다.");
            }
        }

        for (OrderLine line : lines) {
            found.get(line.productId()).decrease(line.quantity());
        }

        return new Order(lines, OrderStatus.CREATED);
    }

    public void cancel(List<Stock> stocks) {
        if (OrderStatus.CANCELED.equals(this.status())) {
            return;
        }

        Map<Long, Stock> found = findStocks(lines, stocks);

        for (OrderLine line : lines) {
            found.get(line.productId()).restore(line.quantity());
        }

        this.status = OrderStatus.CANCELED;
    }

    private static Map<Long, Stock> findStocks(List<OrderLine> lines, List<Stock> stocks) {
        Map<Long, Stock> stockMap = stocks.stream()
                .collect(Collectors.toMap(
                        Stock::productId,
                        Function.identity()
                ));

        for (OrderLine line : lines) {
            if (!stockMap.containsKey(line.productId())) {
                throw new IllegalArgumentException("존재하지 않는 상품입니다.");
            }
        }

        return stockMap;
    }

    public List<OrderLine> lines() {
        return lines;
    }

    public OrderStatus status() {
        return status;
    }
}
