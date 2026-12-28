package com.omnistock.externalorder.application;

import com.omnistock.externalorder.domain.ExternalOrder;
import com.omnistock.externalorder.infrastructure.ExternalOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExternalOrderQueryService {

    private final ExternalOrderRepository externalOrderRepository;

    public ExternalOrderQueryService(ExternalOrderRepository externalOrderRepository) {
        this.externalOrderRepository = externalOrderRepository;
    }

    @Transactional(readOnly = true)
    public ExternalOrder get(long externalOrderId) {
        return externalOrderRepository.findWithLinesById(externalOrderId)
                .orElseThrow(() -> new ExternalOrderNotFoundException(
                        "외부 주문이 존재하지 않습니다. externalOrderId=" + externalOrderId));
    }
}
