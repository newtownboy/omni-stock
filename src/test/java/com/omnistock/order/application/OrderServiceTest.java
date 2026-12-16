package com.omnistock.order.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.omnistock.order.domain.InvalidOrderException;
import com.omnistock.order.domain.Order;
import com.omnistock.order.domain.OrderLine;
import com.omnistock.order.infrastructure.OrderRepository;
import com.omnistock.stock.domain.InsufficientStockException;
import com.omnistock.support.DbFixture;
import com.omnistock.support.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 스펙: docs/specs/003-persistence.md
 * 테스트에 @Transactional을 붙이지 않는다. 커밋된 결과를 SQL로 직접 확인한다.
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, DbFixture.class})
class OrderServiceTest {

    @Autowired
    OrderService orderService;

    @Autowired
    DbFixture db;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        db.clear();
    }

    @Nested
    class 생성 {

        @Test
        @DisplayName("SVC-1: 주문하면 주문과 라인이 저장되고 재고가 줄어든 채로 커밋된다")
        void place() {
            db.insertStock(1L, 10);
            db.insertStock(2L, 5);

            Long orderId = orderService.place(List.of(new OrderLine(1L, 3), new OrderLine(2L, 2)));

            assertThat(orderId).isNotNull();
            assertThat(db.orderStatus(orderId)).isEqualTo("CREATED");
            assertThat(db.orderLines(orderId)).containsExactly(List.of(1L, 3), List.of(2L, 2));
            assertThat(db.stockQuantity(1L)).isEqualTo(7);
            assertThat(db.stockQuantity(2L)).isEqualTo(3);
        }

        @Test
        @DisplayName("SVC-2: 재고가 부족하면 예외가 나고 아무것도 커밋되지 않는다")
        void placeWithInsufficientStock() {
            db.insertStock(1L, 10);
            db.insertStock(2L, 1);

            assertThatThrownBy(() -> orderService.place(List.of(new OrderLine(1L, 3), new OrderLine(2L, 2))))
                    .isInstanceOf(InsufficientStockException.class);
            assertThat(db.stockQuantity(1L)).isEqualTo(10);
            assertThat(db.stockQuantity(2L)).isEqualTo(1);
            assertThat(db.orderCount()).isZero();
        }

        @Test
        @DisplayName("SVC-3: 재고가 없는 상품이 있으면 예외가 나고 아무것도 커밋되지 않는다")
        void placeWithMissingStock() {
            db.insertStock(1L, 10);

            assertThatThrownBy(() -> orderService.place(List.of(new OrderLine(1L, 3), new OrderLine(2L, 1))))
                    .isInstanceOf(InvalidOrderException.class);
            assertThat(db.stockQuantity(1L)).isEqualTo(10);
            assertThat(db.orderCount()).isZero();
        }

        @Test
        @DisplayName("SVC-7: 라인은 넘긴 순서대로 저장된다")
        void placeKeepsLineOrder() {
            db.insertStock(1L, 10);
            db.insertStock(2L, 5);

            Long orderId = orderService.place(List.of(new OrderLine(2L, 1), new OrderLine(1L, 1)));

            assertThat(db.orderLines(orderId)).containsExactly(List.of(2L, 1), List.of(1L, 1));
        }

        @Test
        @DisplayName("SVC-8: DB에서 다시 읽은 주문도 lines()로 라인을 바꿀 수 없다")
        void loadedOrderLinesAreUnmodifiable() {
            db.insertStock(1L, 10);
            Long orderId = orderService.place(List.of(new OrderLine(1L, 3)));

            tx.executeWithoutResult(status -> {
                Order loaded = orderRepository.findById(orderId).orElseThrow();
                assertThatThrownBy(() -> loaded.lines().add(new OrderLine(2L, 1)))
                        .isInstanceOf(UnsupportedOperationException.class);
            });
            assertThat(db.orderLines(orderId)).containsExactly(List.of(1L, 3));
        }
    }

    @Nested
    class 취소 {

        @Test
        @DisplayName("SVC-4: 취소하면 주문이 CANCELED가 되고 재고가 복원된 채로 커밋된다")
        void cancel() {
            db.insertStock(1L, 10);
            db.insertStock(2L, 5);
            Long orderId = orderService.place(List.of(new OrderLine(1L, 3), new OrderLine(2L, 2)));

            orderService.cancel(orderId);

            assertThat(db.orderStatus(orderId)).isEqualTo("CANCELED");
            assertThat(db.stockQuantity(1L)).isEqualTo(10);
            assertThat(db.stockQuantity(2L)).isEqualTo(5);
        }

        @Test
        @DisplayName("SVC-5: 이미 취소된 주문을 다시 취소해도 예외가 없고 재고는 한 번만 복원된다")
        void cancelTwice() {
            db.insertStock(1L, 10);
            db.insertStock(2L, 5);
            Long orderId = orderService.place(List.of(new OrderLine(1L, 3), new OrderLine(2L, 2)));
            orderService.cancel(orderId);

            assertThatCode(() -> orderService.cancel(orderId)).doesNotThrowAnyException();
            assertThat(db.orderStatus(orderId)).isEqualTo("CANCELED");
            assertThat(db.stockQuantity(1L)).isEqualTo(10);
            assertThat(db.stockQuantity(2L)).isEqualTo(5);
        }

        @Test
        @DisplayName("SVC-6: 없는 주문을 취소하면 OrderNotFoundException이 난다")
        void cancelUnknownOrder() {
            assertThatThrownBy(() -> orderService.cancel(999L))
                    .isInstanceOf(OrderNotFoundException.class);
        }
    }
}
