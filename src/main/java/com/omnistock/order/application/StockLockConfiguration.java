package com.omnistock.order.application;

import com.omnistock.order.infrastructure.OrderRepository;
import com.omnistock.stock.infrastructure.StockRepository;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(StockLockProperties.class)
class StockLockConfiguration {

    @Bean
    StockChangeStrategy stockChangeStrategy(
            StockLockProperties properties, OrderRepository orderRepository, StockRepository stockRepository) {
        return switch (properties.strategy()) {
            case PESSIMISTIC -> new EntityStockChange(orderRepository, stockRepository::findAllForUpdate);
            case OPTIMISTIC -> new EntityStockChange(orderRepository, stockRepository::findAllInOrder);
            case CONDITIONAL -> new ConditionalStockChange(orderRepository, stockRepository);
        };
    }
}
