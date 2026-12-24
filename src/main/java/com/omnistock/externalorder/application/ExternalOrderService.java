package com.omnistock.externalorder.application;

import com.omnistock.common.persistence.ConstraintViolations;
import com.omnistock.common.persistence.RetryingTransaction;
import com.omnistock.externalorder.domain.ExternalOrder;
import com.omnistock.externalorder.domain.ExternalOrderLine;
import com.omnistock.externalorder.domain.Mall;
import com.omnistock.externalorder.infrastructure.ExternalOrderRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class ExternalOrderService {

    private static final String ORDER_NO_CONSTRAINT = "uk_external_order_no";

    private final ExternalOrderRepository externalOrderRepository;
    private final RetryingTransaction transaction;

    public ExternalOrderService(ExternalOrderRepository externalOrderRepository, RetryingTransaction transaction) {
        this.externalOrderRepository = externalOrderRepository;
        this.transaction = transaction;
    }

    /**
     * 외부 주문을 저장하고 커밋한다. 중복은 미리 조회하지 않고 유니크 제약으로 막는다.
     * 돌아왔을 때 커밋돼 있어야 하고 데드락이면 새 트랜잭션이 필요해서, 바깥 트랜잭션은 NEVER로 막는다.
     */
    @Transactional(propagation = Propagation.NEVER)
    public ReceivedExternalOrder receive(Mall mall, String externalOrderNo, List<ExternalOrderLine> lines) {
        // DB가 마이크로초까지만 저장한다
        Instant receivedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        ExternalOrder received = new ExternalOrder(mall, externalOrderNo, lines, receivedAt);

        try {
            // 저장하다 롤백된 엔티티에는 ID가 남을 수 있어서 시도할 때마다 새로 만든다
            ExternalOrder saved = transaction.execute(() -> externalOrderRepository.saveAndFlush(
                    new ExternalOrder(mall, externalOrderNo, lines, receivedAt)));

            return new ReceivedExternalOrder(saved, true);
        } catch (DataIntegrityViolationException e) {
            if (!ConstraintViolations.isViolationOf(e, ORDER_NO_CONSTRAINT)) {
                throw e;
            }
            return new ReceivedExternalOrder(findSame(received), false);
        }
    }

    private ExternalOrder findSame(ExternalOrder received) {
        ExternalOrder existing = externalOrderRepository
                .findWithLinesByMallAndExternalOrderNo(received.mall(), received.externalOrderNo())
                .orElseThrow();

        if (!existing.hasSameContent(received)) {
            throw new ExternalOrderMismatchException("같은 주문번호로 내용이 다른 주문이 이미 있습니다. mall="
                    + received.mall() + ", externalOrderNo=" + received.externalOrderNo());
        }

        return existing;
    }
}
