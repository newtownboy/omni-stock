package com.omnistock.externalorder.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.omnistock.externalorder.domain.ExternalOrder;
import com.omnistock.externalorder.domain.ExternalOrderLine;
import com.omnistock.externalorder.domain.ExternalOrderStatus;
import com.omnistock.externalorder.domain.Mall;
import com.omnistock.support.DbFixture;
import com.omnistock.support.TestcontainersConfiguration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * 스펙: docs/specs/007-external-order.md (외부 주문 접수 — PR 2, 조회)
 * 라인 번호를 0부터 매기는지 1부터 매기는지 스펙에 없어서, SQL로 넣지 않고 접수해서 준비한다.
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, DbFixture.class})
class ExternalOrderQueryServiceTest {

    private static final ExternalOrderLine WATER = new ExternalOrderLine("1001", "6병", "탄산수", 2);
    private static final ExternalOrderLine COFFEE = new ExternalOrderLine("2002", null, "원두", 1);

    @Autowired
    ExternalOrderQueryService externalOrderQueryService;

    @Autowired
    ExternalOrderService externalOrderService;

    @Autowired
    DbFixture db;

    @BeforeEach
    void setUp() {
        db.clear();
    }

    @Test
    @DisplayName("EXT 계약: 외부 주문을 조회하면 받은 시각과 라인까지 받은 순서대로 읽는다")
    void getExternalOrder() {
        Long id = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(COFFEE, WATER)).order().id();
        db.jdbc().update("update external_order set received_at = '2026-01-02 03:04:05.123456' where id = ?", id);

        ExternalOrder order = externalOrderQueryService.get(id);

        assertThat(order.id()).isEqualTo(id);
        assertThat(order.mall()).isEqualTo(Mall.MALL_A);
        assertThat(order.externalOrderNo()).isEqualTo("A-1");
        assertThat(order.status()).isEqualTo(ExternalOrderStatus.WAITING);
        assertThat(order.orderId()).isNull();
        assertThat(order.receivedAt()).isEqualTo(Instant.parse("2026-01-02T03:04:05.123456Z"));
        assertThat(order.lines()).containsExactly(COFFEE, WATER);
    }

    @Test
    @DisplayName("EXT 계약: 접수할 때 돌려준 받은 시각은 마이크로초까지이고 나중에 조회한 값과 같다")
    void receivedAtIsSameAfterReceive() {
        // 시계가 우연히 마이크로초로 떨어지는 때가 있어 여러 번 접수한다.
        for (int i = 0; i < 20; i++) {
            ExternalOrder received = externalOrderService.receive(Mall.MALL_A, "A-" + i, List.of(WATER)).order();

            assertThat(received.receivedAt().getNano() % 1_000).as("마이크로초 아래 자리").isZero();
            assertThat(externalOrderQueryService.get(received.id()).receivedAt()).isEqualTo(received.receivedAt());
        }
    }

    @Test
    @DisplayName("EXT 계약: 다시 읽은 외부 주문의 lines()도 수정할 수 없다")
    void linesAreUnmodifiable() {
        Long id = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER)).order().id();

        ExternalOrder order = externalOrderQueryService.get(id);

        assertThatThrownBy(() -> order.lines().add(COFFEE)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> order.lines().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("EXT 계약: 없는 외부 주문을 조회하면 ExternalOrderNotFoundException이 난다")
    void getUnknownExternalOrder() {
        long unknownId = db.nextExternalOrderId();

        assertThatThrownBy(() -> externalOrderQueryService.get(unknownId))
                .isInstanceOf(ExternalOrderNotFoundException.class);
    }
}
