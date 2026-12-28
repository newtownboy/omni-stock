package com.omnistock.externalorder.domain;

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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 외부몰에서 받은 주문. 우리 주문(orders)과 따로 저장한다. */
@Entity
@Table(name = "external_order")
public class ExternalOrder {

    private static final int ORDER_NO_MAX_LENGTH = 50;
    private static final int MAX_LINES = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    private Mall mall;

    private String externalOrderNo;

    @Enumerated(EnumType.STRING)
    private ExternalOrderStatus status;

    private Long orderId;

    private Instant receivedAt;

    @ElementCollection
    @CollectionTable(name = "external_order_line", joinColumns = @JoinColumn(name = "external_order_id"))
    @OrderColumn(name = "line_no")
    private List<ExternalOrderLine> lines = new ArrayList<>();

    protected ExternalOrder() {

    }

    public ExternalOrder(Mall mall, String externalOrderNo, List<ExternalOrderLine> lines, Instant receivedAt) {
        String strippedOrderNo = ExternalOrderLine.stripToEmpty(externalOrderNo);
        validate(mall, strippedOrderNo, lines);

        this.mall = mall;
        this.externalOrderNo = strippedOrderNo;
        this.status = ExternalOrderStatus.WAITING;
        this.receivedAt = receivedAt;
        this.lines = new ArrayList<>(lines);
    }

    private static void validate(Mall mall, String externalOrderNo, List<ExternalOrderLine> lines) {
        if (mall == null) {
            throw new InvalidExternalOrderException("몰이 없습니다.");
        }
        if (externalOrderNo.isEmpty() || externalOrderNo.length() > ORDER_NO_MAX_LENGTH) {
            throw new InvalidExternalOrderException("주문번호는 1~50자여야 합니다. 길이=" + externalOrderNo.length());
        }
        if (lines == null || lines.isEmpty() || lines.size() > MAX_LINES) {
            throw new InvalidExternalOrderException("라인은 1~100개여야 합니다.");
        }
        for (ExternalOrderLine line : lines) {
            if (mall.providesItemNo() && line.itemNo().isEmpty()) {
                throw new InvalidExternalOrderException(mall + " 주문에는 상품번호가 있어야 합니다.");
            }
            if (!mall.providesItemNo() && !line.itemNo().isEmpty()) {
                throw new InvalidExternalOrderException(mall + " 주문에는 상품번호를 넣을 수 없습니다.");
            }
        }
    }

    /** 라인의 연결 키와 수량이 같은지 본다. 라인 순서는 보지 않는다. */
    public boolean hasSameContent(ExternalOrder other) {
        return countByContent().equals(other.countByContent());
    }

    private Map<LineContent, Long> countByContent() {
        return lines.stream()
                .map(line -> new LineContent(
                        mall.providesItemNo() ? line.itemNo() : line.itemName(), line.option(), line.quantity()))
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }

    public Long id() {
        return id;
    }

    public Mall mall() {
        return mall;
    }

    public String externalOrderNo() {
        return externalOrderNo;
    }

    public ExternalOrderStatus status() {
        return status;
    }

    public Long orderId() {
        return orderId;
    }

    public Instant receivedAt() {
        return receivedAt;
    }

    public List<ExternalOrderLine> lines() {
        return Collections.unmodifiableList(lines);
    }

    private record LineContent(String item, String option, int quantity) {
    }
}
