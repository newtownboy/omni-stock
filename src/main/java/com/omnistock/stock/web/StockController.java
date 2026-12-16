package com.omnistock.stock.web;

import com.omnistock.stock.application.StockQueryService;
import com.omnistock.stock.domain.Stock;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/stocks")
public class StockController {
    private final StockQueryService stockQueryService;

    public StockController(StockQueryService stockQueryService) {
        this.stockQueryService = stockQueryService;
    }

    @GetMapping("/{productId}")
    public StockResponse get(@PathVariable Long productId) {
        Stock stock = stockQueryService.get(productId);

        return StockResponse.from(stock);
    }
}
