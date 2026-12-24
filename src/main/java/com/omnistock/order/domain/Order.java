package com.omnistock.order.domain;

import com.omnistock.stock.domain.InsufficientStockException;
import com.omnistock.stock.domain.Stock;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Entity
@Table(name = "orders")
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ElementCollection
    @CollectionTable(name = "order_line", joinColumns = @JoinColumn(name = "order_id"))
    @OrderColumn(name = "line_no")
    private List<OrderLine> lines = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    protected Order() {

    }

    private Order(List<OrderLine> lines, OrderStatus status) {
        this.lines = new ArrayList<>(lines);
        this.status = status;
    }

    /** 라인만 검사해서 주문을 만든다. 재고 확인과 차감은 부르는 쪽이 한다. */
    public static Order create(List<OrderLine> lines) {
        validateLines(lines);

        return new Order(lines, OrderStatus.CREATED);
    }

    public static Order place(List<OrderLine> lines, List<Stock> stocks) {
        validateLines(lines);

        Map<Long, Stock> found = findStocks(lines, stocks);

        for (OrderLine line : lines) {
            if (found.get(line.productId()).quantity() < line.quantity()) {
                throw new InsufficientStockException(
                        "재고가 부족합니다. productId=" + line.productId()
                                + ", 요청 수량=" + line.quantity()
                                + ", 현재 재고=" + found.get(line.productId()).quantity());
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

    /**
     * 상태만 취소로 바꾼다. 재고 복원은 부르는 쪽이 한다.
     *
     * @return 이번에 취소됐으면 true, 이미 취소된 주문이면 false
     */
    public boolean markCanceled() {
        if (OrderStatus.CANCELED.equals(status)) {
            return false;
        }

        this.status = OrderStatus.CANCELED;

        return true;
    }

    private static void validateLines(List<OrderLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new InvalidOrderException("라인은 비어있을 수 없습니다.");
        }

        Set<Long> seenIds = new HashSet<>();
        boolean isProductIdDuplicated = lines.stream()
                .anyMatch(line -> !seenIds.add(line.productId()));

        if (isProductIdDuplicated) {
            throw new InvalidOrderException("같은 productId 라인이 두 개 이상입니다.");
        }
    }

    private static Map<Long, Stock> findStocks(List<OrderLine> lines, List<Stock> stocks) {
        Map<Long, Stock> stockMap = stocks.stream()
                .collect(Collectors.toMap(
                        Stock::productId,
                        Function.identity(),
                        (existing, duplicate) -> {
                            throw new IllegalArgumentException(
                                    "같은 상품의 재고가 두 개 이상입니다. productId=" + existing.productId());
                        }
                ));

        for (OrderLine line : lines) {
            if (!stockMap.containsKey(line.productId())) {
                throw new InvalidOrderException("존재하지 않는 상품입니다. productId=" + line.productId());
            }
        }

        return stockMap;
    }

    public List<OrderLine> lines() {
        return Collections.unmodifiableList(lines);
    }

    public OrderStatus status() {
        return status;
    }

    public Long id() {
        return id;
    }
}
