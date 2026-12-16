package com.omnistock.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 스펙: docs/specs/001-stock.md
 */
class StockTest {

    @Test
    @DisplayName("STK-1: 재고 10개에서 3개를 차감하면 7개가 남는다")
    void decrease() {
        Stock stock = new Stock(1L, 10);

        stock.decrease(3);

        assertThat(stock.quantity()).isEqualTo(7);
    }

    @Test
    @DisplayName("STK-1a: 재고 10개에서 10개를 차감하면 0개가 남는다")
    void decreaseAll() {
        Stock stock = new Stock(1L, 10);

        stock.decrease(10);

        assertThat(stock.quantity()).isZero();
    }

    @Test
    @DisplayName("STK-2: 남은 재고보다 많이 차감하면 예외가 나고, 재고는 그대로다")
    void decreaseMoreThanRemaining() {
        Stock stock = new Stock(1L, 10);

        assertThatThrownBy(() -> stock.decrease(11))
                .isInstanceOf(InsufficientStockException.class);
        assertThat(stock.quantity()).isEqualTo(10);
    }

    @ParameterizedTest(name = "차감 수량 = {0}")
    @ValueSource(ints = {0, -1})
    @DisplayName("STK-3: 0 이하의 수량으로 차감하면 예외가 난다")
    void decreaseWithNonPositiveQuantity(int quantity) {
        Stock stock = new Stock(1L, 10);

        assertThatThrownBy(() -> stock.decrease(quantity))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("STK-4: 주문 취소(보상) 시 차감했던 수량이 복원된다")
    void restore() {
        Stock stock = new Stock(1L, 10);
        stock.decrease(3);

        stock.restore(3);

        assertThat(stock.quantity()).isEqualTo(10);
    }

    @ParameterizedTest(name = "복원 수량 = {0}")
    @ValueSource(ints = {0, -1})
    @DisplayName("STK-5: 0 이하의 수량으로 복원하면 예외가 난다")
    void restoreWithNonPositiveQuantity(int quantity) {
        Stock stock = new Stock(1L, 10);

        assertThatThrownBy(() -> stock.restore(quantity))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("STK-6: 음수 수량으로 재고를 만들면 예외가 난다")
    void createWithNegativeQuantity() {
        assertThatThrownBy(() -> new Stock(1L, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
