package com.omnistock.externalorder.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 스펙: docs/specs/007-external-order.md (Java 계약 — PR 2)
 */
class ExternalOrderLineTest {

    @ParameterizedTest(name = "수량 = {0}")
    @ValueSource(ints = {1, 10_000})
    @DisplayName("EXT-8: 수량은 1~10,000이다")
    void createWithValidQuantity(int quantity) {
        assertThat(new ExternalOrderLine("1001", "6병", "탄산수", quantity).quantity()).isEqualTo(quantity);
    }

    @ParameterizedTest(name = "수량 = {0}")
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 10_001})
    @DisplayName("EXT-8: 수량이 1~10,000 밖이면 예외가 난다")
    void createWithInvalidQuantity(int quantity) {
        assertThatThrownBy(() -> new ExternalOrderLine("1001", "6병", "탄산수", quantity))
                .isInstanceOf(InvalidExternalOrderException.class);
    }

    static Stream<String> validItemNames() {
        return Stream.of("가", "가".repeat(200));
    }

    @ParameterizedTest(name = "상품명 = [{0}]")
    @MethodSource("validItemNames")
    @DisplayName("EXT 계약: 상품명은 1~200자다")
    void createWithValidItemName(String itemName) {
        assertThat(new ExternalOrderLine("1001", "6병", itemName, 1).itemName()).isEqualTo(itemName);
    }

    static Stream<String> invalidItemNames() {
        return Stream.of("", "   ", "\u3000\u3000", "가".repeat(201));
    }

    @ParameterizedTest(name = "상품명 = [{0}]")
    @NullSource
    @MethodSource("invalidItemNames")
    @DisplayName("EXT 계약: 상품명이 없거나 공백뿐이거나 200자를 넘으면 예외가 난다")
    void createWithInvalidItemName(String itemName) {
        assertThatThrownBy(() -> new ExternalOrderLine("1001", "6병", itemName, 1))
                .isInstanceOf(InvalidExternalOrderException.class);
    }

    @Test
    @DisplayName("EXT 계약: 상품번호는 50자까지다")
    void createWithMaxLengthItemNo() {
        String itemNo = "1".repeat(50);

        assertThat(new ExternalOrderLine(itemNo, "6병", "탄산수", 1).itemNo()).isEqualTo(itemNo);
    }

    @Test
    @DisplayName("EXT 계약: 상품번호가 50자를 넘으면 예외가 난다")
    void createWithTooLongItemNo() {
        assertThatThrownBy(() -> new ExternalOrderLine("1".repeat(51), "6병", "탄산수", 1))
                .isInstanceOf(InvalidExternalOrderException.class);
    }

    @Test
    @DisplayName("EXT 계약: 옵션은 200자까지다")
    void createWithMaxLengthOption() {
        String option = "가".repeat(200);

        assertThat(new ExternalOrderLine("1001", option, "탄산수", 1).option()).isEqualTo(option);
    }

    @Test
    @DisplayName("EXT 계약: 옵션이 200자를 넘으면 예외가 난다")
    void createWithTooLongOption() {
        assertThatThrownBy(() -> new ExternalOrderLine("1001", "가".repeat(201), "탄산수", 1))
                .isInstanceOf(InvalidExternalOrderException.class);
    }

    @ParameterizedTest(name = "공백 = [{0}]")
    @ValueSource(strings = {" ", "\u3000", " \u3000 "})
    @DisplayName("EXT-14: 상품번호, 옵션, 상품명 앞뒤의 공백과 전각 공백을 뺀다")
    void stripValues(String space) {
        ExternalOrderLine line = new ExternalOrderLine(
                space + "1001" + space, space + "6병" + space, space + "탄산수" + space, 1);

        assertThat(line).isEqualTo(new ExternalOrderLine("1001", "6병", "탄산수", 1));
        assertThat(line.itemNo()).isEqualTo("1001");
        assertThat(line.option()).isEqualTo("6병");
        assertThat(line.itemName()).isEqualTo("탄산수");
    }

    @Test
    @DisplayName("EXT-14: 가운데 공백은 그대로 둔다")
    void keepInnerSpaces() {
        ExternalOrderLine line = new ExternalOrderLine("10  01", "6\u3000병", "[특가]  탄산수", 1);

        assertThat(line.itemNo()).isEqualTo("10  01");
        assertThat(line.option()).isEqualTo("6\u3000병");
        assertThat(line.itemName()).isEqualTo("[특가]  탄산수");
    }

    @Test
    @DisplayName("EXT-14: 길이는 앞뒤 공백을 뺀 뒤에 센다")
    void lengthIsCountedAfterStrip() {
        ExternalOrderLine line = new ExternalOrderLine(
                " " + "1".repeat(50) + " ", " " + "가".repeat(200) + " ", " " + "나".repeat(200) + " ", 1);

        assertThat(line.itemNo()).hasSize(50);
        assertThat(line.option()).hasSize(200);
        assertThat(line.itemName()).hasSize(200);
    }

    @ParameterizedTest(name = "값 = [{0}]")
    @NullSource
    @ValueSource(strings = {"", "  ", "\u3000"})
    @DisplayName("EXT 계약: 상품번호가 null이거나 공백뿐이면 빈 문자열이다")
    void blankItemNoBecomesEmpty(String itemNo) {
        assertThat(new ExternalOrderLine(itemNo, "6병", "탄산수", 1).itemNo()).isEmpty();
    }

    @ParameterizedTest(name = "값 = [{0}]")
    @NullSource
    @ValueSource(strings = {"", "  ", "\u3000"})
    @DisplayName("EXT 계약: 옵션이 null이거나 공백뿐이면 빈 문자열이다")
    void blankOptionBecomesEmpty(String option) {
        assertThat(new ExternalOrderLine("1001", option, "탄산수", 1).option()).isEmpty();
    }
}
