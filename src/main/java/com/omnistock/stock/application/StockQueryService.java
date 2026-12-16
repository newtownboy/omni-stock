package com.omnistock.stock.application;

import com.omnistock.stock.domain.Stock;
import com.omnistock.stock.infrastructure.StockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 재고 조회. 락 없이 읽는다(스펙 005). 잠그지 않는 읽기는 다른 트랜잭션의 FOR UPDATE를 기다리지 않는다.
 */
@Service
public class StockQueryService {

    private final StockRepository stockRepository;

    public StockQueryService(StockRepository stockRepository) {
        this.stockRepository = stockRepository;
    }

    @Transactional(readOnly = true)
    public Stock get(long productId) {
        return stockRepository.findById(productId)
                .orElseThrow(() -> new StockNotFoundException("재고가 존재하지 않습니다. productId=" + productId));
    }
}
