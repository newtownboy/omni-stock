package com.omnistock.externalorder.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 스펙: docs/specs/007-external-order.md (Java 계약 — PR 2)
 */
class MallTest {

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource({"MALL_A, true", "MALL_B, true", "MALL_C, false"})
    @DisplayName("EXT 계약: A몰과 B몰은 상품번호를 주고 C몰은 주지 않는다")
    void providesItemNo(Mall mall, boolean expected) {
        assertThat(mall.providesItemNo()).isEqualTo(expected);
    }
}
