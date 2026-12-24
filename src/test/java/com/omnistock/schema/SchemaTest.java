package com.omnistock.schema;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.omnistock.support.DbFixture;
import com.omnistock.support.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;

/**
 * 스펙: docs/specs/003-persistence.md (스키마), docs/specs/007-external-order.md (스키마 V3)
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
}
