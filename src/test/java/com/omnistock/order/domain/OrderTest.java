package com.omnistock.order.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.omnistock.stock.domain.InsufficientStockException;
import com.omnistock.stock.domain.Stock;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 스펙: docs/specs/002-order.md
 */
class OrderTest {

    @Nested
    class 생성 {

        @Test
        @DisplayName("ORD-1: 여러 상품을 주문하면 라인마다 재고가 차감되고 CREATED 상태가 된다")
        void place() {
            Stock stock1 = new Stock(1L, 10);
            Stock stock2 = new Stock(2L, 5);
            List<OrderLine> lines = List.of(new OrderLine(1L, 3), new OrderLine(2L, 2));

            Order order = Order.place(lines, List.of(stock1, stock2));

            assertThat(order.status()).isEqualTo(OrderStatus.CREATED);
            assertThat(stock1.quantity()).isEqualTo(7);
            assertThat(stock2.quantity()).isEqualTo(3);
            assertThat(order.lines()).containsExactly(new OrderLine(1L, 3), new OrderLine(2L, 2));
        }

        @Test
        @DisplayName("ORD-2: 한 상품이라도 재고가 부족하면 예외가 나고, 어떤 재고도 차감되지 않는다")
        void placeWithInsufficientStock() {
            Stock stock1 = new Stock(1L, 10);
            Stock stock2 = new Stock(2L, 1);
            List<OrderLine> lines = List.of(new OrderLine(1L, 3), new OrderLine(2L, 2));

            assertThatThrownBy(() -> Order.place(lines, List.of(stock1, stock2)))
                    .isInstanceOf(InsufficientStockException.class);
            assertThat(stock1.quantity()).isEqualTo(10);
            assertThat(stock2.quantity()).isEqualTo(1);
        }

        @Test
        @DisplayName("ORD-3: 라인 없이 주문하면 예외가 난다")
        void placeWithoutLines() {
            Stock stock1 = new Stock(1L, 10);

            assertThatThrownBy(() -> Order.place(List.of(), List.of(stock1)))
                    .isInstanceOf(InvalidOrderException.class);
        }

        @Test
        @DisplayName("ORD-4: 같은 상품이 두 라인에 있으면 예외가 나고, 재고는 그대로다")
        void placeWithDuplicateProduct() {
            Stock stock1 = new Stock(1L, 10);
            List<OrderLine> lines = List.of(new OrderLine(1L, 3), new OrderLine(1L, 8));

            assertThatThrownBy(() -> Order.place(lines, List.of(stock1)))
                    .isInstanceOf(InvalidOrderException.class);
            assertThat(stock1.quantity()).isEqualTo(10);
        }

        @Test
        @DisplayName("ORD-5: 재고를 찾을 수 없는 상품이 있으면 예외가 나고, 재고는 그대로다")
        void placeWithMissingStock() {
            Stock stock1 = new Stock(1L, 10);
            List<OrderLine> lines = List.of(new OrderLine(1L, 3), new OrderLine(2L, 1));

            assertThatThrownBy(() -> Order.place(lines, List.of(stock1)))
                    .isInstanceOf(InvalidOrderException.class);
            assertThat(stock1.quantity()).isEqualTo(10);
        }

        @ParameterizedTest(name = "라인 수량 = {0}")
        @ValueSource(ints = {0, -1})
        @DisplayName("ORD-6: 0 이하의 수량으로 주문 라인을 만들면 예외가 난다")
        void createLineWithNonPositiveQuantity(int quantity) {
            assertThatThrownBy(() -> new OrderLine(1L, quantity))
                    .isInstanceOf(InvalidOrderException.class);
        }

        @Test
        @DisplayName("ORD-11: 넘겨준 라인 목록을 바꾸거나 lines()를 수정해도 주문은 바뀌지 않는다")
        void linesAreCopied() {
            Stock stock1 = new Stock(1L, 10);
            List<OrderLine> lines = new ArrayList<>(List.of(new OrderLine(1L, 3)));

            Order order = Order.place(lines, List.of(stock1));
            lines.add(new OrderLine(2L, 1));

            assertThat(order.lines()).containsExactly(new OrderLine(1L, 3));
            assertThatThrownBy(() -> order.lines().add(new OrderLine(2L, 1)))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    class 취소 {

        @Test
        @DisplayName("ORD-7: 주문을 취소하면 차감했던 수량만큼 재고가 돌아오고 CANCELED 상태가 된다")
        void cancel() {
            Stock stock1 = new Stock(1L, 10);
            Stock stock2 = new Stock(2L, 5);
            Order order = Order.place(
                    List.of(new OrderLine(1L, 3), new OrderLine(2L, 2)), List.of(stock1, stock2));

            order.cancel(List.of(stock1, stock2));

            assertThat(order.status()).isEqualTo(OrderStatus.CANCELED);
            assertThat(stock1.quantity()).isEqualTo(10);
            assertThat(stock2.quantity()).isEqualTo(5);
        }

        @Test
        @DisplayName("ORD-8: 이미 취소된 주문을 다시 취소해도 예외가 없고, 재고는 한 번만 복원된다")
        void cancelTwice() {
            Stock stock1 = new Stock(1L, 10);
            Stock stock2 = new Stock(2L, 5);
            List<Stock> stocks = List.of(stock1, stock2);
            Order order = Order.place(List.of(new OrderLine(1L, 3), new OrderLine(2L, 2)), stocks);
            order.cancel(stocks);

            assertThatCode(() -> order.cancel(stocks)).doesNotThrowAnyException();
            assertThat(order.status()).isEqualTo(OrderStatus.CANCELED);
            assertThat(stock1.quantity()).isEqualTo(10);
            assertThat(stock2.quantity()).isEqualTo(5);
        }

        @Test
        @DisplayName("ORD-9: 주문을 취소하면 그 주문이 차감한 수량만 돌아온다")
        void cancelRestoresOnlyOwnQuantity() {
            Stock stock1 = new Stock(1L, 10);
            Order orderA = Order.place(List.of(new OrderLine(1L, 3)), List.of(stock1));
            Order.place(List.of(new OrderLine(1L, 2)), List.of(stock1));

            orderA.cancel(List.of(stock1));

            assertThat(stock1.quantity()).isEqualTo(8);
        }

        @Test
        @DisplayName("ORD-10: 취소할 때 재고를 찾을 수 없는 상품이 있으면 예외가 나고, 상태와 재고는 그대로다")
        void cancelWithMissingStock() {
            Stock stock1 = new Stock(1L, 10);
            Stock stock2 = new Stock(2L, 5);
            Order order = Order.place(
                    List.of(new OrderLine(1L, 3), new OrderLine(2L, 2)), List.of(stock1, stock2));

            assertThatThrownBy(() -> order.cancel(List.of(stock1)))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(order.status()).isEqualTo(OrderStatus.CREATED);
            assertThat(stock1.quantity()).isEqualTo(7);
            assertThat(stock2.quantity()).isEqualTo(3);
        }
    }

    @Nested
    class 재고_목록 {

        @Test
        @DisplayName("ORD-12: 같은 상품의 재고가 두 개 들어오면 예외가 나고, 어떤 재고도 바뀌지 않는다")
        void placeWithDuplicateStocks() {
            Stock stockA = new Stock(1L, 10);
            Stock stockB = new Stock(1L, 5);

            assertThatThrownBy(() -> Order.place(List.of(new OrderLine(1L, 3)), List.of(stockA, stockB)))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(stockA.quantity()).isEqualTo(10);
            assertThat(stockB.quantity()).isEqualTo(5);
        }
    }
}
