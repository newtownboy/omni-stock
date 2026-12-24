package com.omnistock.order.application;

import com.omnistock.order.domain.OrderLine;
import com.omnistock.stock.application.StockConflictException;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.core.retry.Retryable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;

/**
 * 주문 생성과 취소. 낙관적 락 충돌이 나면 새 트랜잭션에서 다시 시도한다.
 * 바깥에 트랜잭션이 있으면 재시도도 그 안에서 돌게 되므로 NEVER로 막는다.
 */
@Service
@Transactional(propagation = Propagation.NEVER)
public class OrderService {

    private final OrderTransaction orderTransaction;
    private final RetryTemplate retryTemplate;

    OrderService(OrderTransaction orderTransaction, StockLockProperties properties) {
        this.orderTransaction = orderTransaction;
        this.retryTemplate = new RetryTemplate(RetryPolicy.builder()
                .includes(OptimisticLockingFailureException.class)
                .maxRetries(properties.maxAttempts() - 1)
                .delay(Duration.ofMillis(10))
                .jitter(Duration.ofMillis(10))
                .multiplier(1.5)
                .maxDelay(Duration.ofMillis(100))
                .build());
    }

    public Long place(List<OrderLine> lines) {
        return retryOnConflict(() -> orderTransaction.place(lines));
    }

    public void cancel(Long orderId) {
        retryOnConflict(() -> {
            orderTransaction.cancel(orderId);
            return null;
        });
    }

    private <T> T retryOnConflict(Retryable<T> work) {
        try {
            return retryTemplate.execute(work);
        } catch (RetryException e) {
            if (e.getCause() instanceof OptimisticLockingFailureException) {
                throw new StockConflictException("재고 변경 충돌이 이어져 처리하지 못했습니다.", e);
            }
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw new IllegalStateException(e);
        }
    }
}
