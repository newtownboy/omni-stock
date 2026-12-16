package com.omnistock.order.application;

import java.util.NoSuchElementException;

public class OrderNotFoundException extends NoSuchElementException {

    public OrderNotFoundException(String message) {
        super(message);
    }
}
