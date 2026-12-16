package com.omnistock.stock.application;

import java.util.NoSuchElementException;

public class StockNotFoundException extends NoSuchElementException {

    public StockNotFoundException(String message) {
        super(message);
    }
}
