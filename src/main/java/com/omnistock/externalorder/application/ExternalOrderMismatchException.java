package com.omnistock.externalorder.application;

/** 같은 몰의 같은 주문번호로 내용이 다른 주문이 이미 있다. */
public class ExternalOrderMismatchException extends RuntimeException {

    public ExternalOrderMismatchException(String message) {
        super(message);
    }
}
