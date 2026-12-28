package com.omnistock.externalorder.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.fail;

import com.omnistock.externalorder.domain.ExternalOrder;
import com.omnistock.externalorder.domain.ExternalOrderLine;
import com.omnistock.externalorder.domain.ExternalOrderStatus;
import com.omnistock.externalorder.domain.InvalidExternalOrderException;
import com.omnistock.externalorder.domain.Mall;
import com.omnistock.support.DbFixture;
import com.omnistock.support.DbFixture.ExternalOrderLineRow;
import com.omnistock.support.TestcontainersConfiguration;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 스펙: docs/specs/007-external-order.md (외부 주문 접수 — PR 2)
 * 테스트에 @Transactional을 붙이지 않는다. 커밋된 결과를 SQL로 직접 확인한다.
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, DbFixture.class})
class ExternalOrderServiceTest {

    private static final ExternalOrderLine WATER = new ExternalOrderLine("1001", "6병", "탄산수", 2);
    private static final ExternalOrderLine COFFEE = new ExternalOrderLine("2002", "500g", "원두", 1);

    private static final ExternalOrderLineRow WATER_ROW = new ExternalOrderLineRow("1001", "6병", "탄산수", 2);
    private static final ExternalOrderLineRow COFFEE_ROW = new ExternalOrderLineRow("2002", "500g", "원두", 1);

    @Autowired
    ExternalOrderService externalOrderService;

    @Autowired
    DbFixture db;

    @Autowired
    DataSource dataSource;

    @Autowired
    TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        db.clear();
    }

    @Test
    @DisplayName("EXT-1: 접수하면 외부 주문과 라인이 받은 순서대로 저장되고 WAITING이다")
    void receive() {
        ReceivedExternalOrder received = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(COFFEE, WATER));

        assertThat(received.created()).isTrue();
        ExternalOrder order = received.order();
        assertThat(order.id()).isNotNull();
        assertThat(order.mall()).isEqualTo(Mall.MALL_A);
        assertThat(order.externalOrderNo()).isEqualTo("A-1");
        assertThat(order.status()).isEqualTo(ExternalOrderStatus.WAITING);
        assertThat(order.orderId()).isNull();
        assertThat(order.lines()).containsExactly(COFFEE, WATER);
        assertThat(db.externalOrder(order.id()))
                .containsEntry("mall", "MALL_A")
                .containsEntry("external_order_no", "A-1")
                .containsEntry("status", "WAITING")
                .containsEntry("order_id", null);
        assertThat(db.externalOrderLines(order.id())).containsExactly(COFFEE_ROW, WATER_ROW);
        assertThat(db.externalOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("EXT 계약: 라인 번호는 0부터 받은 순서대로 매긴다")
    void lineNoStartsFromZero() {
        Long id = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(COFFEE, WATER)).order().id();

        assertThat(db.jdbc().queryForList(
                "select line_no from external_order_line where external_order_id = ? order by line_no",
                Integer.class, id)).containsExactly(0, 1);
        assertThat(db.externalOrderLines(id)).containsExactly(COFFEE_ROW, WATER_ROW);
    }

    @Test
    @DisplayName("EXT 계약: 문자열 최대 길이와 최대 수량, 라인 100개까지 저장된다")
    void receiveWithMaxValues() {
        String orderNo = "가".repeat(50);
        ExternalOrderLine line = new ExternalOrderLine("나".repeat(50), "다".repeat(200), "라".repeat(200), 10_000);

        ExternalOrder order = externalOrderService
                .receive(Mall.MALL_A, orderNo, Collections.nCopies(100, line)).order();

        assertThat(db.externalOrder(order.id())).containsEntry("external_order_no", orderNo);
        assertThat(db.externalOrderLines(order.id()))
                .hasSize(100)
                .containsOnly(new ExternalOrderLineRow(
                        "나".repeat(50), "다".repeat(200), "라".repeat(200), 10_000));
    }

    @Test
    @DisplayName("EXT 계약: 받은 시각을 UTC로 저장한다")
    void receivedAtIsStoredInUtc() {
        Instant before = Instant.now();

        ExternalOrder order = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER)).order();

        // DB는 마이크로초까지만 저장하므로 앞뒤로 1초를 더 본다. 시간대가 틀리면 몇 시간씩 어긋난다.
        assertThat(db.externalOrderReceivedAt(order.id()))
                .isBetween(before.minusSeconds(1), Instant.now().plusSeconds(1));
    }

    @Test
    @DisplayName("EXT-2: 같은 내용으로 다시 접수하면 저장된 외부 주문의 지금 상태를 주고 새로 만들지 않는다")
    void receiveAgain() {
        Long id = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER, COFFEE)).order().id();
        long orderId = db.insertOrder("CREATED");
        db.jdbc().update("update external_order set status = 'ORDERED', order_id = ? where id = ?", orderId, id);

        ReceivedExternalOrder again = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER, COFFEE));

        assertThat(again.created()).isFalse();
        assertThat(again.order().id()).isEqualTo(id);
        assertThat(again.order().status()).isEqualTo(ExternalOrderStatus.ORDERED);
        assertThat(again.order().orderId()).isEqualTo(orderId);
        assertThat(again.order().lines()).containsExactly(WATER, COFFEE);
        assertThat(db.externalOrder(id)).containsEntry("status", "ORDERED").containsEntry("order_id", orderId);
        assertThat(db.externalOrderCount()).isEqualTo(1);
        assertThat(db.externalOrderLineCount()).isEqualTo(2);
        assertThat(db.orderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("EXT-2: 다시 접수해도 받은 시각은 처음 받은 그대로다")
    void receiveAgainKeepsReceivedAt() {
        Long id = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER)).order().id();
        db.jdbc().update("update external_order set received_at = '2026-01-02 03:04:05.123456' where id = ?", id);

        ExternalOrder again = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER)).order();

        Instant first = Instant.parse("2026-01-02T03:04:05.123456Z");
        assertThat(again.receivedAt()).isEqualTo(first);
        assertThat(db.externalOrderReceivedAt(id)).isEqualTo(first);
    }

    @Test
    @DisplayName("EXT 계약: 다시 접수해서 받은 외부 주문의 lines()도 수정할 수 없다")
    void linesOfExistingOrderAreUnmodifiable() {
        externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER));

        ExternalOrder again = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER)).order();

        assertThatThrownBy(() -> again.lines().add(COFFEE)).isInstanceOf(UnsupportedOperationException.class);
    }

    static Stream<Arguments> differentLines() {
        return Stream.of(
                Arguments.of("상품번호", List.of(new ExternalOrderLine("1002", "6병", "탄산수", 2), COFFEE)),
                Arguments.of("옵션", List.of(new ExternalOrderLine("1001", "12병", "탄산수", 2), COFFEE)),
                Arguments.of("수량", List.of(new ExternalOrderLine("1001", "6병", "탄산수", 3), COFFEE)),
                Arguments.of("라인 빠짐", List.of(WATER)),
                Arguments.of("라인 추가", List.of(WATER, COFFEE, COFFEE)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("differentLines")
    @DisplayName("EXT-4: 주문번호는 같고 라인이 다르면 예외가 나고 저장된 내용은 그대로다")
    void receiveWithDifferentLines(String name, List<ExternalOrderLine> lines) {
        Long id = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER, COFFEE)).order().id();
        Map<String, Object> before = db.externalOrder(id);
        Instant receivedAt = db.externalOrderReceivedAt(id);

        assertThatThrownBy(() -> externalOrderService.receive(Mall.MALL_A, "A-1", lines))
                .isInstanceOf(ExternalOrderMismatchException.class);

        assertThat(db.externalOrderCount()).isEqualTo(1);
        assertThat(db.externalOrder(id)).isEqualTo(before);
        assertThat(db.externalOrderReceivedAt(id)).isEqualTo(receivedAt);
        assertThat(db.externalOrderLines(id)).containsExactly(WATER_ROW, COFFEE_ROW);
        assertThat(db.externalOrderLineCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("EXT-5: 다른 몰의 같은 주문번호는 다른 주문으로 저장한다")
    void receiveSameOrderNoFromOtherMall() {
        ReceivedExternalOrder fromA = externalOrderService.receive(Mall.MALL_A, "100", List.of(WATER));

        ReceivedExternalOrder fromB = externalOrderService.receive(Mall.MALL_B, "100", List.of(WATER));

        assertThat(fromB.created()).isTrue();
        assertThat(fromB.order().id()).isNotEqualTo(fromA.order().id());
        assertThat(db.externalOrder(fromB.order().id())).containsEntry("mall", "MALL_B");
        assertThat(db.externalOrderCount()).isEqualTo(2);
    }

    @ParameterizedTest(name = "상품번호 = [{0}]")
    @NullSource
    @ValueSource(strings = {"", "\u3000"})
    @DisplayName("EXT-6: 상품번호를 주는 몰에서 상품번호 없이 접수하면 예외가 나고 저장하지 않는다")
    void receiveWithoutItemNo(String itemNo) {
        List<ExternalOrderLine> lines = List.of(new ExternalOrderLine(itemNo, "6병", "탄산수", 2));

        assertThatThrownBy(() -> externalOrderService.receive(Mall.MALL_A, "A-1", lines))
                .isInstanceOf(InvalidExternalOrderException.class);
        assertNothingStored();
    }

    @Test
    @DisplayName("EXT-7: 상품번호를 주지 않는 몰은 상품명과 옵션만으로 접수하고 상품번호는 빈 문자열로 저장한다")
    void receiveFromMallWithoutItemNo() {
        ReceivedExternalOrder received = externalOrderService.receive(
                Mall.MALL_C, "C-1", List.of(new ExternalOrderLine(null, "6병", "탄산수", 2)));

        assertThat(received.created()).isTrue();
        assertThat(db.externalOrderLines(received.order().id()))
                .containsExactly(new ExternalOrderLineRow("", "6병", "탄산수", 2));
    }

    @Test
    @DisplayName("EXT 계약: 옵션이 없으면 빈 문자열로 저장한다")
    void receiveWithoutOption() {
        ExternalOrder order = externalOrderService.receive(
                Mall.MALL_A, "A-1", List.of(new ExternalOrderLine("1001", null, "탄산수", 2))).order();

        assertThat(db.externalOrderLines(order.id()))
                .containsExactly(new ExternalOrderLineRow("1001", "", "탄산수", 2));
    }

    @ParameterizedTest(name = "라인 {0}개")
    @ValueSource(ints = {0, 101})
    @DisplayName("EXT-8: 라인이 없거나 101개면 예외가 나고 저장하지 않는다")
    void receiveWithInvalidLineCount(int count) {
        List<ExternalOrderLine> lines = Collections.nCopies(count, WATER);

        assertThatThrownBy(() -> externalOrderService.receive(Mall.MALL_A, "A-1", lines))
                .isInstanceOf(InvalidExternalOrderException.class);
        assertNothingStored();
    }

    @Test
    @DisplayName("EXT 계약: 라인 목록이 null이면 예외가 나고 저장하지 않는다")
    void receiveWithNullLines() {
        assertThatThrownBy(() -> externalOrderService.receive(Mall.MALL_A, "A-1", null))
                .isInstanceOf(InvalidExternalOrderException.class);
        assertNothingStored();
    }

    @Test
    @DisplayName("EXT-9: 라인 순서만 바꿔 다시 접수하면 이미 있는 주문이고 저장된 순서는 처음 그대로다")
    void receiveAgainInDifferentLineOrder() {
        Long id = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER, COFFEE)).order().id();

        ReceivedExternalOrder again = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(COFFEE, WATER));

        assertThat(again.created()).isFalse();
        assertThat(again.order().id()).isEqualTo(id);
        assertThat(again.order().lines()).containsExactly(WATER, COFFEE);
        assertThat(db.externalOrderLines(id)).containsExactly(WATER_ROW, COFFEE_ROW);
        assertThat(db.externalOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("EXT-9: 상품번호를 주는 몰에서 상품명만 바꿔 다시 접수하면 이미 있는 주문이고 상품명은 처음 그대로다")
    void receiveAgainWithDifferentItemName() {
        Long id = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER)).order().id();

        ReceivedExternalOrder again = externalOrderService.receive(
                Mall.MALL_A, "A-1", List.of(new ExternalOrderLine("1001", "6병", "[특가] 탄산수", 2)));

        assertThat(again.created()).isFalse();
        assertThat(again.order().id()).isEqualTo(id);
        assertThat(again.order().lines()).containsExactly(WATER);
        assertThat(db.externalOrderLines(id)).containsExactly(WATER_ROW);
        assertThat(db.externalOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("EXT-10: 상품번호를 주지 않는 몰에서 상품명을 바꿔 다시 접수하면 예외가 나고 저장된 내용은 그대로다")
    void receiveAgainWithDifferentItemNameFromMallWithoutItemNo() {
        Long id = externalOrderService.receive(
                Mall.MALL_C, "C-1", List.of(new ExternalOrderLine(null, "6병", "탄산수", 2))).order().id();
        List<ExternalOrderLine> renamed = List.of(new ExternalOrderLine(null, "6병", "[특가] 탄산수", 2));

        assertThatThrownBy(() -> externalOrderService.receive(Mall.MALL_C, "C-1", renamed))
                .isInstanceOf(ExternalOrderMismatchException.class);
        assertThat(db.externalOrderLines(id)).containsExactly(new ExternalOrderLineRow("", "6병", "탄산수", 2));
        assertThat(db.externalOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("EXT-11: 상품번호를 주지 않는 몰에 상품번호를 넣어 접수하면 예외가 나고 저장하지 않는다")
    void receiveWithUnexpectedItemNo() {
        assertThatThrownBy(() -> externalOrderService.receive(Mall.MALL_C, "C-1", List.of(WATER)))
                .isInstanceOf(InvalidExternalOrderException.class);
        assertNothingStored();
    }

    @Test
    @DisplayName("EXT-13: 이미 시작된 트랜잭션 안에서 접수하면 IllegalTransactionStateException이고 저장하지 않는다")
    void receiveInsideTransaction() {
        tx.executeWithoutResult(status ->
                assertThatThrownBy(() -> externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER)))
                        .isInstanceOf(IllegalTransactionStateException.class));

        assertNothingStored();
    }

    @ParameterizedTest(name = "공백 = [{0}]")
    @ValueSource(strings = {" ", "\u3000"})
    @DisplayName("EXT-14: 값 앞뒤에 공백을 붙여 접수하면 공백을 빼고 저장하고, 공백 없이 다시 보내면 이미 있는 주문이다")
    void receiveWithSpaces(String space) {
        ExternalOrderLine spaced = new ExternalOrderLine(
                space + "1001" + space, space + "6병" + space, space + "탄산수" + space, 2);

        Long id = externalOrderService.receive(Mall.MALL_A, space + "A-1" + space, List.of(spaced)).order().id();
        ReceivedExternalOrder again = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER));

        assertThat(db.externalOrder(id)).containsEntry("external_order_no", "A-1");
        assertThat(db.externalOrderLines(id)).containsExactly(WATER_ROW);
        assertThat(again.created()).isFalse();
        assertThat(again.order().id()).isEqualTo(id);
        assertThat(db.externalOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("EXT-15: 주문번호의 대소문자가 다르면 다른 주문으로 저장한다")
    void receiveOrderNoInDifferentCase() {
        Long lower = externalOrderService.receive(Mall.MALL_A, "a-1", List.of(WATER)).order().id();

        ReceivedExternalOrder upper = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER));

        assertThat(upper.created()).isTrue();
        assertThat(db.externalOrder(lower)).containsEntry("external_order_no", "a-1");
        assertThat(db.externalOrder(upper.order().id())).containsEntry("external_order_no", "A-1");
        assertThat(db.externalOrderCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("EXT-16: 같은 상품이 두 라인에 나뉘어 있으면 라인 2개를 그대로 저장한다")
    void receiveSameItemInTwoLines() {
        ReceivedExternalOrder received = externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER, WATER));

        assertThat(received.created()).isTrue();
        assertThat(db.externalOrderLines(received.order().id())).containsExactly(WATER_ROW, WATER_ROW);
    }

    static Stream<Arguments> splitLines() {
        List<ExternalOrderLine> single = List.of(WATER);
        ExternalOrderLine oneWater = new ExternalOrderLine("1001", "6병", "탄산수", 1);
        List<ExternalOrderLine> split = List.of(oneWater, oneWater);
        ExternalOrderLineRow oneWaterRow = new ExternalOrderLineRow("1001", "6병", "탄산수", 1);
        return Stream.of(
                Arguments.of("한 줄 → 두 줄", single, split, List.of(WATER_ROW)),
                Arguments.of("두 줄 → 한 줄", split, single, List.of(oneWaterRow, oneWaterRow)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("splitLines")
    @DisplayName("EXT-17: 수량의 합이 같아도 라인을 나눠 담은 방식이 다르면 예외가 나고 저장된 내용은 그대로다")
    void receiveAgainWithSplitLines(
            String name, List<ExternalOrderLine> first, List<ExternalOrderLine> second,
            List<ExternalOrderLineRow> storedRows) {
        Long id = externalOrderService.receive(Mall.MALL_A, "A-1", first).order().id();
        Map<String, Object> before = db.externalOrder(id);
        Instant receivedAt = db.externalOrderReceivedAt(id);

        assertThatThrownBy(() -> externalOrderService.receive(Mall.MALL_A, "A-1", second))
                .isInstanceOf(ExternalOrderMismatchException.class);

        assertThat(db.externalOrderCount()).isEqualTo(1);
        assertThat(db.externalOrder(id)).isEqualTo(before);
        assertThat(db.externalOrderReceivedAt(id)).isEqualTo(receivedAt);
        assertThat(db.externalOrderLines(id)).containsExactlyElementsOf(storedRows);
        assertThat(db.externalOrderLineCount()).isEqualTo(storedRows.size());
    }

    @Test
    @DisplayName("EXT 계약: 주문번호 중복이 아닌 제약 위반은 다른 예외로 바꾸지 않고, 외부 주문도 저장하지 않는다")
    void receiveWithOtherConstraintViolation() {
        // 다음 외부 주문 ID의 라인을 미리 넣어 라인 PK를 충돌시킨다. 라인 번호가 0부터인지 1부터인지는 정하지 않는다.
        long nextId = db.nextExternalOrderId();
        db.insertOrphanExternalOrderLine(nextId, 0);
        db.insertOrphanExternalOrderLine(nextId, 1);

        Throwable thrown = catchThrowable(() -> externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER)));

        assertThat(thrown)
                .isNotNull()
                .isNotInstanceOf(ExternalOrderMismatchException.class)
                .isNotInstanceOf(ExternalOrderNotFoundException.class)
                .isNotInstanceOf(InvalidExternalOrderException.class);
        // 의도한 라인 PK 충돌 때문에 실패했는지 본다.
        assertThat(thrown).rootCause()
                .isInstanceOf(SQLIntegrityConstraintViolationException.class)
                .hasMessageContaining("external_order_line.PRIMARY");
        assertThat(db.externalOrderCount()).isZero();
        assertThat(db.externalOrderLineCount()).isEqualTo(2);
    }

    @RepeatedTest(5)
    @DisplayName("EXT-3: 같은 주문을 동시에 10번 접수하면 1건만 새로 저장하고 9건은 이미 있는 주문이다")
    void receiveConcurrently() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(10);
        Receptions result;
        try {
            result = collect(executor, startReceptions(executor, 10));
        } finally {
            stop(executor);
        }

        assertOnlyOneCreated(result, 9);
    }

    @Test
    @DisplayName("EXT-12: 먼저 넣은 트랜잭션이 롤백되면 기다리던 5건 중 1건만 새로 저장하고 4건은 이미 있는 주문이다")
    void receiveWhenFirstInsertRollsBack() throws Exception {
        // 풀 10개 중 최소 7개를 쓴다: 먼저 넣은 트랜잭션 1, 접수 5, 대기 확인 1
        ExecutorService executor = Executors.newFixedThreadPool(5);
        Receptions result;
        try (Connection first = dataSource.getConnection()) {
            List<Future<ReceivedExternalOrder>> futures;
            first.setAutoCommit(false);
            try {
                insertExternalOrder(first);
                futures = startReceptions(executor, 5);
                awaitBlockedInserts(5);
            } finally {
                first.rollback();
            }
            result = collect(executor, futures);
        } finally {
            stop(executor);
        }

        assertOnlyOneCreated(result, 4);
    }

    private void insertExternalOrder(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                insert into external_order (mall, external_order_no, status, received_at)
                values ('MALL_A', 'A-1', 'WAITING', utc_timestamp(6))
                """)) {
            statement.setQueryTimeout(5);
            assertThat(statement.executeUpdate()).isEqualTo(1);
        }
    }

    /**
     * 외부 주문 INSERT가 count건 막혀 있을 때까지 최대 10초 기다린다.
     * innodb_trx는 PROCESS 권한이 필요해서, 같은 계정의 연결은 권한 없이 보이는 processlist를 쓴다.
     * 막 실행된 INSERT와 구분하려고 같은 연결들이 5번 연속 INSERT 중인지 본다.
     */
    private void awaitBlockedInserts(int count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        Set<Long> previous = Set.of();
        int sameCount = 0;
        while (System.nanoTime() < deadline) {
            Set<Long> current = insertingConnectionIds();
            if (current.size() != count) {
                sameCount = 0;
            } else {
                sameCount = current.equals(previous) ? sameCount + 1 : 1;
            }
            if (sameCount == 5) {
                return;
            }
            previous = current;
            Thread.sleep(50);
        }
        fail("10초 안에 외부 주문 INSERT %d건이 기다리는 상태가 되지 않았다. 마지막으로 본 연결=%s", count, previous);
    }

    private Set<Long> insertingConnectionIds() {
        return Set.copyOf(db.jdbc().queryForList("""
                select id from information_schema.processlist
                where db = database() and command in ('Query', 'Execute') and lower(info) like 'insert%external_order%'
                """, Long.class));
    }

    /** 같은 주문의 접수 count건을 동시에 출발시킨다. */
    private List<Future<ReceivedExternalOrder>> startReceptions(ExecutorService executor, int count)
            throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ReceivedExternalOrder>> futures = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                return externalOrderService.receive(Mall.MALL_A, "A-1", List.of(WATER, COFFEE));
            }));
        }
        assertThat(ready.await(10, TimeUnit.SECONDS)).as("모두 출발 준비").isTrue();
        start.countDown();
        return futures;
    }

    /** 전체 대기를 60초로 제한하고 성공과 예외를 모은다. */
    private Receptions collect(ExecutorService executor, List<Future<ReceivedExternalOrder>> futures)
            throws InterruptedException {
        executor.shutdown();
        assertThat(executor.awaitTermination(60, TimeUnit.SECONDS)).as("60초 안에 모두 끝남").isTrue();

        List<ReceivedExternalOrder> received = new ArrayList<>();
        List<Throwable> failures = new ArrayList<>();
        for (Future<ReceivedExternalOrder> future : futures) {
            try {
                received.add(future.get());
            } catch (ExecutionException e) {
                failures.add(e.getCause());
            }
        }
        return new Receptions(received, failures);
    }

    /** 실패해도 남은 접수가 다음 테스트에 끼어들지 않게 잠시 기다린다. */
    private void stop(ExecutorService executor) throws InterruptedException {
        executor.shutdownNow();
        executor.awaitTermination(10, TimeUnit.SECONDS);
    }

    private void assertOnlyOneCreated(Receptions result, int existing) {
        assertThat(result.failures()).isEmpty();
        assertThat(result.received()).filteredOn(ReceivedExternalOrder::created).hasSize(1);
        assertThat(result.received()).filteredOn(received -> !received.created()).hasSize(existing);
        Long id = result.received().getFirst().order().id();
        assertThat(result.received()).allSatisfy(received -> assertThat(received.order().id()).isEqualTo(id));
        assertThat(db.externalOrderCount()).isEqualTo(1);
        assertThat(db.externalOrderLines(id)).containsExactly(WATER_ROW, COFFEE_ROW);
        assertThat(db.externalOrderLineCount()).isEqualTo(2);
        assertThat(db.orderCount()).isLessThanOrEqualTo(1);
    }

    private void assertNothingStored() {
        assertThat(db.externalOrderCount()).isZero();
        assertThat(db.externalOrderLineCount()).isZero();
    }

    private record Receptions(List<ReceivedExternalOrder> received, List<Throwable> failures) {
    }
}
