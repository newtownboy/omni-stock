package com.omnistock.product.web;

import com.omnistock.product.domain.Product;
import com.omnistock.product.domain.ProductStatus;

public record ProductResponse(Long productId, String code, String name, ProductStatus status) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(product.id(), product.code(), product.name(), product.status());
    }
}
