package com.omnistock.stock.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "stock")
public class Stock {
    @Id
    private long productId;
    private int quantity;
    @Version
    private long version;

    protected Stock() {

    }

    public Stock(long productId, int quantity) {
        if (quantity < 0) {
            throw new IllegalArgumentException("재고 수량은 마이너스가 될 수 없습니다. 요청=" + quantity);
        }

        this.productId = productId;
        this.quantity = quantity;
    }

    public void decrease(int quantity) {
        validatePositive(quantity);

        if (this.quantity < quantity) {
            throw new InsufficientStockException("차감될 재고는 현재 재고보다 많을 수 없습니다. 요청=" + quantity + ", 현재=" + this.quantity);
        }

        this.quantity -= quantity;
    }

    public void restore(int quantity) {
        validatePositive(quantity);

        this.quantity += quantity;
    }

    private void validatePositive(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("요청 수량은 0이하가 될 수 없습니다. 요청=" + quantity);
        }
    }

    public int quantity() {
        return quantity;
    }

    public long productId() {
        return productId;
    }
}
