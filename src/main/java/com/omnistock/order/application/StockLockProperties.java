package com.omnistock.order.application;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 재고 락 방식 설정(스펙 006).
 *
 * @param maxAttempts 낙관적 락 충돌 때 최대 시도 횟수. 첫 시도를 포함한다
 */
@Validated
@ConfigurationProperties("omni-stock.stock-lock")
record StockLockProperties(
        @NotNull @DefaultValue("pessimistic") Strategy strategy,
        @Min(1) @DefaultValue("20") int maxAttempts) {

    enum Strategy {
        PESSIMISTIC,
        CONDITIONAL,
        OPTIMISTIC
    }
}
