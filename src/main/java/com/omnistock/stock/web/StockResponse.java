package com.omnistock.stock.web;

import com.omnistock.stock.domain.Stock;

public record StockResponse(long productId, int quantity) {

    public static StockResponse from(Stock stock) {
        return new StockResponse(stock.productId(), stock.quantity());
    }
}
