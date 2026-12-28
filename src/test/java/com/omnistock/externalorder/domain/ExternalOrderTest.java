package com.omnistock.externalorder.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 스펙: docs/specs/007-external-order.md (Java 계약 — PR 2)
 */
class ExternalOrderTest {

    private static final Instant RECEIVED_AT = Instant.parse("2026-12-25T00:30:00Z");
    private static final ExternalOrderLine WATER = new ExternalOrderLine("1001", "6병", "탄산수", 2);
    private static final ExternalOrderLine COFFEE = new ExternalOrderLine("2002", "500g", "원두", 1);
    private static final ExternalOrderLine NO_ITEM_NO = new ExternalOrderLine(null, "6병", "탄산수", 2);

    private static ExternalOrder order(Mall mall, ExternalOrderLine... lines) {
        return new ExternalOrder(mall, "A-1", List.of(lines), RECEIVED_AT);
    }

    @Nested
    class 생성 {

        @Test
        @DisplayName("EXT-1: 외부 주문은 WAITING으로 시작하고 라인은 받은 순서대로다")
        void create() {
            ExternalOrder order = order(Mall.MALL_A, COFFEE, WATER);

            assertThat(order.id()).isNull();
            assertThat(order.mall()).isEqualTo(Mall.MALL_A);
            assertThat(order.externalOrderNo()).isEqualTo("A-1");
            assertThat(order.status()).isEqualTo(ExternalOrderStatus.WAITING);
            assertThat(order.orderId()).isNull();
            assertThat(order.receivedAt()).isEqualTo(RECEIVED_AT);
            assertThat(order.lines()).containsExactly(COFFEE, WATER);
        }

        @Test
        @DisplayName("EXT 계약: 몰이 null이면 예외가 난다")
        void createWithoutMall() {
            assertThatThrownBy(() -> order(null, WATER)).isInstanceOf(InvalidExternalOrderException.class);
        }

        static Stream<String> validOrderNos() {
            return Stream.of("1", "가".repeat(50));
        }

        @ParameterizedTest(name = "주문번호 = [{0}]")
        @MethodSource("validOrderNos")
        @DisplayName("EXT 계약: 주문번호는 1~50자다")
        void createWithValidOrderNo(String orderNo) {
            ExternalOrder order = new ExternalOrder(Mall.MALL_A, orderNo, List.of(WATER), RECEIVED_AT);

            assertThat(order.externalOrderNo()).isEqualTo(orderNo);
        }

        static Stream<String> invalidOrderNos() {
            return Stream.of("", "   ", "\u3000", "1".repeat(51));
        }

        @ParameterizedTest(name = "주문번호 = [{0}]")
        @NullSource
        @MethodSource("invalidOrderNos")
        @DisplayName("EXT 계약: 주문번호가 없거나 공백뿐이거나 50자를 넘으면 예외가 난다")
        void createWithInvalidOrderNo(String orderNo) {
            assertThatThrownBy(() -> new ExternalOrder(Mall.MALL_A, orderNo, List.of(WATER), RECEIVED_AT))
                    .isInstanceOf(InvalidExternalOrderException.class);
        }

        @ParameterizedTest(name = "공백 = [{0}]")
        @ValueSource(strings = {" ", "\u3000"})
        @DisplayName("EXT-14: 주문번호 앞뒤의 공백과 전각 공백을 빼고, 길이는 뺀 뒤에 센다")
        void stripOrderNo(String space) {
            String orderNo = "1".repeat(50);

            ExternalOrder order =
                    new ExternalOrder(Mall.MALL_A, space + orderNo + space, List.of(WATER), RECEIVED_AT);

            assertThat(order.externalOrderNo()).isEqualTo(orderNo);
        }

        @ParameterizedTest(name = "라인 {0}개")
        @ValueSource(ints = {1, 100})
        @DisplayName("EXT-8: 라인은 1~100개다")
        void createWithValidLineCount(int count) {
            ExternalOrder order =
                    new ExternalOrder(Mall.MALL_A, "A-1", Collections.nCopies(count, WATER), RECEIVED_AT);

            assertThat(order.lines()).hasSize(count);
        }

        @ParameterizedTest(name = "라인 {0}개")
        @ValueSource(ints = {0, 101})
        @DisplayName("EXT-8: 라인이 없거나 101개면 예외가 난다")
        void createWithInvalidLineCount(int count) {
            List<ExternalOrderLine> lines = Collections.nCopies(count, WATER);

            assertThatThrownBy(() -> new ExternalOrder(Mall.MALL_A, "A-1", lines, RECEIVED_AT))
                    .isInstanceOf(InvalidExternalOrderException.class);
        }

        @Test
        @DisplayName("EXT 계약: 라인 목록이 null이면 예외가 난다")
        void createWithNullLines() {
            assertThatThrownBy(() -> new ExternalOrder(Mall.MALL_A, "A-1", null, RECEIVED_AT))
                    .isInstanceOf(InvalidExternalOrderException.class);
        }

        @Test
        @DisplayName("EXT-6: 상품번호를 주는 몰은 한 라인이라도 상품번호가 없으면 예외가 난다")
        void createWithoutItemNo() {
            assertThatThrownBy(() -> order(Mall.MALL_A, WATER, NO_ITEM_NO))
                    .isInstanceOf(InvalidExternalOrderException.class);
        }

        @Test
        @DisplayName("EXT-7: 상품번호를 주지 않는 몰은 상품명과 옵션만으로 만든다")
        void createWithoutItemNoForMallWithoutItemNo() {
            assertThat(order(Mall.MALL_C, NO_ITEM_NO).lines()).containsExactly(NO_ITEM_NO);
        }

        @Test
        @DisplayName("EXT-11: 상품번호를 주지 않는 몰은 한 라인이라도 상품번호가 있으면 예외가 난다")
        void createWithUnexpectedItemNo() {
            assertThatThrownBy(() -> order(Mall.MALL_C, NO_ITEM_NO, WATER))
                    .isInstanceOf(InvalidExternalOrderException.class);
        }

        static Stream<Arguments> ordersWithTwoFaults() {
            List<ExternalOrderLine> valid = List.of(WATER);
            List<ExternalOrderLine> tooMany = Collections.nCopies(101, WATER);
            List<ExternalOrderLine> tooManyWithoutItemNo = Collections.nCopies(101, NO_ITEM_NO);
            return Stream.of(
                    Arguments.of("몰 → 주문번호", null, "", valid, "A-1", valid),
                    Arguments.of("몰 → 상품번호", null, "A-1", List.of(NO_ITEM_NO), "A-1", valid),
                    Arguments.of("주문번호 → 라인 수", Mall.MALL_A, "", List.of(), "", valid),
                    Arguments.of("라인 수 → 상품번호", Mall.MALL_A, "A-1", tooManyWithoutItemNo, "A-1", tooMany));
        }

        /** 예외 타입이 모두 같아서, 앞 규칙만 어겼을 때와 메시지가 같은지로 순서를 본다. */
        @ParameterizedTest(name = "{0}")
        @MethodSource("ordersWithTwoFaults")
        @DisplayName("EXT 계약: 몰, 주문번호, 라인 수, 상품번호 순서로 검사한다")
        void checkOrder(
                String name, Mall mall, String orderNo, List<ExternalOrderLine> lines,
                String orderNoOfFirstFault, List<ExternalOrderLine> linesOfFirstFault) {
            Throwable twoFaults = catchThrowable(() -> new ExternalOrder(mall, orderNo, lines, RECEIVED_AT));
            Throwable firstFault = catchThrowable(
                    () -> new ExternalOrder(mall, orderNoOfFirstFault, linesOfFirstFault, RECEIVED_AT));

            assertThat(firstFault).isInstanceOf(InvalidExternalOrderException.class);
            assertThat(twoFaults)
                    .isInstanceOf(InvalidExternalOrderException.class)
                    .hasMessage(firstFault.getMessage());
        }
    }

    @Nested
    class 라인_목록 {

        @Test
        @DisplayName("EXT 계약: lines()로 받은 목록은 수정할 수 없다")
        void linesAreUnmodifiable() {
            ExternalOrder order = order(Mall.MALL_A, WATER);

            assertThatThrownBy(() -> order.lines().add(COFFEE)).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> order.lines().clear()).isInstanceOf(UnsupportedOperationException.class);
            assertThat(order.lines()).containsExactly(WATER);
        }

        @Test
        @DisplayName("EXT 계약: 생성자에 넘긴 리스트를 나중에 바꿔도 외부 주문은 그대로다")
        void changingGivenListDoesNotAffectOrder() {
            List<ExternalOrderLine> given = new ArrayList<>(List.of(WATER));
            ExternalOrder order = new ExternalOrder(Mall.MALL_A, "A-1", given, RECEIVED_AT);

            given.add(COFFEE);

            assertThat(order.lines()).containsExactly(WATER);
        }
    }

    @Nested
    class 내용_비교 {

        @Test
        @DisplayName("EXT-2: 라인이 같으면 받은 시각이 달라도 같은 내용이다")
        void sameLines() {
            ExternalOrder later =
                    new ExternalOrder(Mall.MALL_A, "A-1", List.of(WATER, COFFEE), RECEIVED_AT.plusSeconds(60));

            assertThat(order(Mall.MALL_A, WATER, COFFEE).hasSameContent(later)).isTrue();
        }

        @Test
        @DisplayName("EXT-9: 라인 순서만 다르면 같은 내용이다")
        void differentLineOrder() {
            assertThat(order(Mall.MALL_A, WATER, COFFEE).hasSameContent(order(Mall.MALL_A, COFFEE, WATER))).isTrue();
        }

        @Test
        @DisplayName("EXT-9: 상품번호를 주는 몰은 상품명만 다르면 같은 내용이다")
        void differentItemNameWithItemNo() {
            ExternalOrderLine renamed = new ExternalOrderLine("1001", "6병", "[특가] 탄산수", 2);

            assertThat(order(Mall.MALL_A, WATER).hasSameContent(order(Mall.MALL_A, renamed))).isTrue();
        }

        @Test
        @DisplayName("EXT-10: 상품번호를 주지 않는 몰은 상품명이 다르면 다른 내용이다")
        void differentItemNameWithoutItemNo() {
            ExternalOrderLine renamed = new ExternalOrderLine(null, "6병", "[특가] 탄산수", 2);

            assertThat(order(Mall.MALL_C, NO_ITEM_NO).hasSameContent(order(Mall.MALL_C, renamed))).isFalse();
        }

        static Stream<Arguments> differentLines() {
            return Stream.of(
                    Arguments.of("상품번호", new ExternalOrderLine("1002", "6병", "탄산수", 2)),
                    Arguments.of("옵션", new ExternalOrderLine("1001", "12병", "탄산수", 2)),
                    Arguments.of("옵션 없음", new ExternalOrderLine("1001", null, "탄산수", 2)),
                    Arguments.of("수량", new ExternalOrderLine("1001", "6병", "탄산수", 3)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("differentLines")
        @DisplayName("EXT-4: 상품번호, 옵션, 수량 중 하나라도 다르면 다른 내용이다")
        void differentKeyOrQuantity(String name, ExternalOrderLine changed) {
            assertThat(order(Mall.MALL_A, WATER).hasSameContent(order(Mall.MALL_A, changed))).isFalse();
        }

        @Test
        @DisplayName("EXT-4: 라인이 더 있으면 어느 쪽에서 비교해도 다른 내용이다")
        void additionalLine() {
            ExternalOrder one = order(Mall.MALL_A, WATER);
            ExternalOrder two = order(Mall.MALL_A, WATER, COFFEE);

            assertThat(one.hasSameContent(two)).isFalse();
            assertThat(two.hasSameContent(one)).isFalse();
        }

        @Test
        @DisplayName("EXT-17: 수량의 합이 같아도 라인을 나눠 담았으면 어느 쪽에서 비교해도 다른 내용이다")
        void splitLines() {
            ExternalOrderLine oneWater = new ExternalOrderLine("1001", "6병", "탄산수", 1);
            ExternalOrder single = order(Mall.MALL_A, WATER);
            ExternalOrder split = order(Mall.MALL_A, oneWater, oneWater);

            assertThat(single.hasSameContent(split)).isFalse();
            assertThat(split.hasSameContent(single)).isFalse();
        }

        @Test
        @DisplayName("EXT-4: 같은 라인이 여러 개면 개수까지 같아야 같은 내용이다")
        void differentDuplicateLineCount() {
            ExternalOrder twoWaters = order(Mall.MALL_A, WATER, WATER, COFFEE);
            ExternalOrder twoCoffees = order(Mall.MALL_A, WATER, COFFEE, COFFEE);

            assertThat(twoWaters.hasSameContent(twoCoffees)).isFalse();
            assertThat(twoCoffees.hasSameContent(twoWaters)).isFalse();
        }
    }
}
