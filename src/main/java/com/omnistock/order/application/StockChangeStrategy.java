package com.omnistock.order.application;

import com.omnistock.order.domain.Order;
import com.omnistock.order.domain.OrderLine;

import java.util.List;

/** 주문과 취소에서 재고를 바꾸는 방식. 이미 시작된 트랜잭션 안에서 부른다. */
interface StockChangeStrategy {

    /** 재고를 줄이고 주문을 저장한다. */
    Order place(List<OrderLine> lines);

    /** 주문을 취소하고 재고를 되돌린다. 이미 취소된 주문이면 재고를 건드리지 않는다. */
    void cancel(Order order);
}
