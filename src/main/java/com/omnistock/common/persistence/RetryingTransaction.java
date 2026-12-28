package com.omnistock.common.persistence;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.time.Duration;
import java.util.function.Supplier;

/**
 * 트랜잭션 하나로 실행하고, 데드락이 나면 새 트랜잭션에서 처음부터 다시 시도한다.
 * 바깥에 트랜잭션이 있으면 다시 시도해도 그 안에서 돌게 되므로, 부르는 쪽이 바깥 트랜잭션을 막아야 한다.
 */
@Component
public class RetryingTransaction {

    private static final int MYSQL_DEADLOCK = 1213;

    private final TransactionTemplate transaction;
    private final RetryTemplate retryOnDeadlock = new RetryTemplate(RetryPolicy.builder()
            .predicate(RetryingTransaction::isDeadlock)
            .maxRetries(3)
            .delay(Duration.ofMillis(10))
            .jitter(Duration.ofMillis(10))
            .build());

    public RetryingTransaction(TransactionTemplate transaction) {
        this.transaction = transaction;
    }

    public <T> T execute(Supplier<T> work) {
        return retryOnDeadlock.invoke(() -> transaction.execute(status -> work.get()));
    }

    private static boolean isDeadlock(Throwable e) {
        return NestedExceptionUtils.getMostSpecificCause(e) instanceof SQLException cause
                && cause.getErrorCode() == MYSQL_DEADLOCK;
    }
}
