package com.omnistock.stock.application;

/** 낙관적 락 충돌이 이어져 정해진 횟수 안에 재고를 바꾸지 못했다. 잠시 뒤 다시 보내면 될 수 있다. */
public class StockConflictException extends RuntimeException {

    public StockConflictException(String message) {
        super(message);
    }

    public StockConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
