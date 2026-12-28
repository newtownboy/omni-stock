package com.omnistock.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.omnistock.support.DbFixture;
import com.omnistock.support.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;

/**
 * 스펙: docs/specs/003-persistence.md (스키마), docs/specs/007-external-order.md (스키마 V3, V4)
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, DbFixture.class})
class SchemaTest {

    @Autowired
    DbFixture db;

    @BeforeEach
    void setUp() {
        db.clear();
    }

    @Test
    @DisplayName("DB-1: 같은 상품의 재고 행은 두 개 생길 수 없다")
    void stockIsUniquePerProduct() {
        db.insertStock(1L, 10);

        assertThatThrownBy(() -> db.insertStock(1L, 5))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("DB-2: 재고 수량은 DB에서도 음수가 될 수 없다")
    void stockQuantityCannotBeNegative() {
        db.insertStock(1L, 0);

        assertThatThrownBy(() -> db.jdbc().update("update stock set quantity = -1 where product_id = 1"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ck_stock_quantity");
    }

    @Test
    @DisplayName("CAT 계약: 같은 코드의 상품 행은 두 개 생길 수 없다 (uk_product_code)")
    void productCodeIsUnique() {
        db.insertProduct("COFFEE-500", "원두 500g", "ACTIVE");

        assertThatThrownBy(() -> db.insertProduct("COFFEE-500", "다른 이름", "ACTIVE"))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_product_code");
    }

    @Test
    @DisplayName("EXT 계약: 같은 몰의 같은 주문번호는 두 개 생길 수 없다 (uk_external_order_no)")
    void externalOrderNoIsUniquePerMall() {
        db.insertExternalOrder("MALL_A", "A-1");

        assertThatThrownBy(() -> db.insertExternalOrder("MALL_A", "A-1"))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_external_order_no");
    }

    @Test
    @DisplayName("EXT-5: 다른 몰의 같은 주문번호는 DB에서도 저장된다")
    void sameExternalOrderNoInOtherMall() {
        db.insertExternalOrder("MALL_A", "100");
        db.insertExternalOrder("MALL_B", "100");

        assertThat(db.externalOrderCount()).isEqualTo(2);
    }

    @ParameterizedTest(name = "수량 = {0}")
    @ValueSource(ints = {1, 10_000})
    @DisplayName("EXT-8: 외부 주문 라인의 수량은 DB에서도 1~10,000이다")
    void externalOrderLineQuantityWithinRange(int quantity) {
        long externalOrderId = db.insertExternalOrder("MALL_A", "A-1");

        db.insertExternalOrderLine(externalOrderId, 1, quantity);

        assertThat(db.externalOrderLineCount()).isEqualTo(1);
    }

    @ParameterizedTest(name = "수량 = {0}")
    @ValueSource(ints = {-1, 0, 10_001})
    @DisplayName("EXT-8: 외부 주문 라인의 수량이 1~10,000 밖이면 DB에서도 막는다")
    void externalOrderLineQuantityOutOfRange(int quantity) {
        long externalOrderId = db.insertExternalOrder("MALL_A", "A-1");

        assertThatThrownBy(() -> db.insertExternalOrderLine(externalOrderId, 1, quantity))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ck_external_order_line_quantity");
    }
}
