package com.omnistock.product.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;

/**
 * 스펙: docs/specs/007-external-order.md (Java 계약 — PR 1)
 */
class ProductTest {

    @Test
    @DisplayName("CAT 계약: 상품은 ACTIVE로 시작하고 저장 전에는 ID가 없다")
    void create() {
        Product product = new Product("COFFEE-500", "원두 500g");

        assertThat(product.id()).isNull();
        assertThat(product.code()).isEqualTo("COFFEE-500");
        assertThat(product.name()).isEqualTo("원두 500g");
        assertThat(product.status()).isEqualTo(ProductStatus.ACTIVE);
    }

    static Stream<String> validCodes() {
        return Stream.of("A", "0", "-", "A".repeat(30));
    }

    @ParameterizedTest(name = "코드 = [{0}]")
    @MethodSource("validCodes")
    @DisplayName("CAT 계약: 코드는 대문자, 숫자, 하이픈 1~30자다")
    void createWithValidCode(String code) {
        assertThat(new Product(code, "원두 500g").code()).isEqualTo(code);
    }

    static Stream<String> invalidCodes() {
        return Stream.of("", " ", "A".repeat(31), "coffee-500", "COFFEE_500", "COFFEE 500", " COFFEE-500",
                "COFFEE-500 ", "COFFEE-500\n", "원두-500");
    }

    @ParameterizedTest(name = "코드 = [{0}]")
    @NullSource
    @MethodSource("invalidCodes")
    @DisplayName("CAT 계약: 코드가 [A-Z0-9-] 1~30자가 아니면 예외가 난다")
    void createWithInvalidCode(String code) {
        assertThatThrownBy(() -> new Product(code, "원두 500g"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<String> validNames() {
        return Stream.of("가", "가".repeat(100));
    }

    @ParameterizedTest(name = "이름 = [{0}]")
    @MethodSource("validNames")
    @DisplayName("CAT 계약: 이름은 1~100자다")
    void createWithValidName(String name) {
        assertThat(new Product("COFFEE-500", name).name()).isEqualTo(name);
    }

    static Stream<String> invalidNames() {
        return Stream.of("", " ", "   ", "가".repeat(101), " " + "가".repeat(101) + " ");
    }

    @ParameterizedTest(name = "이름 = [{0}]")
    @NullSource
    @MethodSource("invalidNames")
    @DisplayName("CAT 계약: 이름이 null이거나 앞뒤 공백을 뺀 이름이 1~100자가 아니면 예외가 난다")
    void createWithInvalidName(String name) {
        assertThatThrownBy(() -> new Product("COFFEE-500", name))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("CAT 계약: 이름의 앞뒤 공백만 빼고 가운데 공백은 그대로 둔다")
    void stripName() {
        assertThat(new Product("COFFEE-500", "  원두  500g ").name()).isEqualTo("원두  500g");
    }

    @Test
    @DisplayName("CAT 계약: 이름 길이는 앞뒤 공백을 뺀 뒤에 센다")
    void nameLengthIsCountedAfterStrip() {
        String name = "가".repeat(100);

        assertThat(new Product("COFFEE-500", "  " + name + "  ").name()).isEqualTo(name);
    }

    @Test
    @DisplayName("CAT-13: 이름 앞뒤의 전각 공백도 뺀다")
    void stripFullWidthSpaceFromName() {
        assertThat(new Product("COFFEE-500", "\u3000원두 500g\u3000").name()).isEqualTo("원두 500g");
    }

    @Test
    @DisplayName("CAT-13: 전각 공백을 빼면 남는 이름이 없을 때 예외가 난다")
    void createWithFullWidthSpaceOnlyName() {
        assertThatThrownBy(() -> new Product("COFFEE-500", "\u3000\u3000"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("CAT-4: 단종하면 DISCONTINUED가 되고, 한 번 더 단종해도 예외 없이 그대로다")
    void discontinueTwice() {
        Product product = new Product("COFFEE-500", "원두 500g");

        product.discontinue();
        assertThat(product.status()).isEqualTo(ProductStatus.DISCONTINUED);

        product.discontinue();
        assertThat(product.status()).isEqualTo(ProductStatus.DISCONTINUED);
    }
}
