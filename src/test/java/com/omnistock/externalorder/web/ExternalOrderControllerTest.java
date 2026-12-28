package com.omnistock.externalorder.web;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.omnistock.externalorder.application.ExternalOrderMismatchException;
import com.omnistock.externalorder.application.ExternalOrderNotFoundException;
import com.omnistock.externalorder.application.ExternalOrderQueryService;
import com.omnistock.externalorder.application.ExternalOrderService;
import com.omnistock.externalorder.application.ReceivedExternalOrder;
import com.omnistock.externalorder.domain.ExternalOrder;
import com.omnistock.externalorder.domain.ExternalOrderLine;
import com.omnistock.externalorder.domain.ExternalOrderStatus;
import com.omnistock.externalorder.domain.InvalidExternalOrderException;
import com.omnistock.externalorder.domain.Mall;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 스펙: docs/specs/007-external-order.md (EXT-W1~W9), 에러 형식은 docs/specs/005-api.md
 * 서비스는 목으로 두고, 요청 검증과 예외 → HTTP 응답 변환만 본다.
 */
@WebMvcTest(ExternalOrderController.class)
class ExternalOrderControllerTest {

    private static final String LINE =
            "{\"itemNo\": \"1001\", \"option\": \"6병\", \"itemName\": \"[특가] 탄산수\", \"quantity\": 2}";

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    ExternalOrderService externalOrderService;

    @MockitoBean
    ExternalOrderQueryService externalOrderQueryService;

    /** ExternalOrder에는 ID와 주문 ID를 넣을 공개 방법이 없어 목으로 만든다. */
    private static ExternalOrder externalOrder(long id, ExternalOrderStatus status, Long orderId) {
        ExternalOrder order = mock(ExternalOrder.class);
        given(order.id()).willReturn(id);
        given(order.mall()).willReturn(Mall.MALL_A);
        given(order.externalOrderNo()).willReturn("A-1");
        given(order.status()).willReturn(status);
        given(order.orderId()).willReturn(orderId);
        given(order.receivedAt()).willReturn(Instant.parse("2026-12-25T00:30:00Z"));
        given(order.lines()).willReturn(List.of(
                new ExternalOrderLine("1001", "6병", "[특가] 탄산수", 2),
                new ExternalOrderLine("2002", null, "원두", 1)));
        return order;
    }

    private static String body(String mall, String orderNo, String lines) {
        return "{\"mall\": " + mall + ", \"externalOrderNo\": " + orderNo + ", \"lines\": " + lines + "}";
    }

    private static String bodyWithLine(String line) {
        return body("\"MALL_A\"", "\"A-1\"", "[" + line + "]");
    }

    private static String line(String itemNo, String option, String itemName, String quantity) {
        return "{\"itemNo\": " + itemNo + ", \"option\": " + option
                + ", \"itemName\": " + itemName + ", \"quantity\": " + quantity + "}";
    }

    private static String quoted(String value) {
        return "\"" + value + "\"";
    }

    private static String lines(int count) {
        return "[" + String.join(",", Collections.nCopies(count, LINE)) + "]";
    }

    private ResultActions receive(String body) throws Exception {
        return mockMvc.perform(post("/external-orders").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void givenAnyOrderIsCreated() {
        ExternalOrder order = externalOrder(1L, ExternalOrderStatus.WAITING, null);
        given(externalOrderService.receive(any(), any(), any())).willReturn(new ReceivedExternalOrder(order, true));
    }

    @Nested
    class 접수 {

        @Test
        @DisplayName("EXT-W1: 새 주문이면 201과 외부 주문 ID, 상태, 주문 ID를 준다")
        void receiveNewOrder() throws Exception {
            ExternalOrder order = externalOrder(1L, ExternalOrderStatus.WAITING, null);
            given(externalOrderService.receive(
                    Mall.MALL_A, "A-1", List.of(new ExternalOrderLine("1001", "6병", "[특가] 탄산수", 2))))
                    .willReturn(new ReceivedExternalOrder(order, true));

            receive(bodyWithLine(LINE))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.externalOrderId").value(1))
                    .andExpect(jsonPath("$.status").value("WAITING"))
                    .andExpect(jsonPath("$.orderId").value(nullValue()));
        }

        @Test
        @DisplayName("EXT-W1: 이미 있는 주문이면 200과 저장된 주문의 지금 상태를 준다")
        void receiveExistingOrder() throws Exception {
            ExternalOrder order = externalOrder(1L, ExternalOrderStatus.ORDERED, 10L);
            given(externalOrderService.receive(any(), any(), any()))
                    .willReturn(new ReceivedExternalOrder(order, false));

            receive(bodyWithLine(LINE))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.externalOrderId").value(1))
                    .andExpect(jsonPath("$.status").value("ORDERED"))
                    .andExpect(jsonPath("$.orderId").value(10));
        }

        @Test
        @DisplayName("EXT-7: 상품번호와 옵션이 없어도 요청 검증을 통과한다")
        void receiveWithoutItemNoAndOption() throws Exception {
            givenAnyOrderIsCreated();

            receive(body("\"MALL_C\"", "\"C-1\"", "[{\"itemName\": \"탄산수\", \"quantity\": 2}]"))
                    .andExpect(status().isCreated());
            verify(externalOrderService).receive(
                    Mall.MALL_C, "C-1", List.of(new ExternalOrderLine(null, null, "탄산수", 2)));
        }

        @Test
        @DisplayName("EXT 설계 결정: 구매자 정보처럼 모르는 필드가 있어도 버리고 받는다")
        void receiveWithUnknownFields() throws Exception {
            givenAnyOrderIsCreated();

            receive("""
                    {"mall": "MALL_A", "externalOrderNo": "A-1",
                     "buyerName": "구매자", "buyerPhone": "000-0000-0000", "address": {"city": "도시"},
                     "lines": [{"itemNo": "1001", "option": "6병", "itemName": "탄산수", "quantity": 2,
                                "receiverName": "받는 사람"}]}
                    """)
                    .andExpect(status().isCreated());
            verify(externalOrderService).receive(
                    Mall.MALL_A, "A-1", List.of(new ExternalOrderLine("1001", "6병", "탄산수", 2)));
        }

        static Stream<Arguments> boundaryBodies() {
            return Stream.of(
                    Arguments.of("주문번호 50자", body("\"MALL_A\"", quoted("1".repeat(50)), lines(1))),
                    Arguments.of("라인 100개", body("\"MALL_A\"", "\"A-1\"", lines(100))),
                    Arguments.of("수량 1", bodyWithLine(line("\"1001\"", "\"6병\"", "\"탄산수\"", "1"))),
                    Arguments.of("수량 10,000", bodyWithLine(line("\"1001\"", "\"6병\"", "\"탄산수\"", "10000"))),
                    Arguments.of("상품명 200자",
                            bodyWithLine(line("\"1001\"", "\"6병\"", quoted("가".repeat(200)), "2"))),
                    Arguments.of("상품번호 50자",
                            bodyWithLine(line(quoted("1".repeat(50)), "\"6병\"", "\"탄산수\"", "2"))),
                    Arguments.of("옵션 200자",
                            bodyWithLine(line("\"1001\"", quoted("가".repeat(200)), "\"탄산수\"", "2"))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("boundaryBodies")
        @DisplayName("EXT-W3, EXT-W4: 경계값까지는 받는다")
        void receiveWithBoundaryValues(String name, String body) throws Exception {
            givenAnyOrderIsCreated();

            receive(body).andExpect(status().isCreated());
        }

        static Stream<String> invalidMallBodies() {
            return Stream.of(
                    "{\"externalOrderNo\": \"A-1\", \"lines\": " + lines(1) + "}",
                    body("null", "\"A-1\"", lines(1)),
                    body("\"\"", "\"A-1\"", lines(1)),
                    body("\"MALL_Z\"", "\"A-1\"", lines(1)),
                    // enum 순번으로 읽어 A몰로 받으면 안 된다.
                    body("0", "\"A-1\"", lines(1)),
                    body("\"0\"", "\"A-1\"", lines(1)));
        }

        @ParameterizedTest(name = "본문 = {0}")
        @MethodSource("invalidMallBodies")
        @DisplayName("EXT-W2: 몰이 없거나 모르는 값이면 400이고 서비스를 부르지 않는다")
        void receiveWithInvalidMall(String body) throws Exception {
            receive(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
            verifyNoInteractions(externalOrderService, externalOrderQueryService);
        }

        static Stream<String> invalidOrderNoBodies() {
            return Stream.of(
                    "{\"mall\": \"MALL_A\", \"lines\": " + lines(1) + "}",
                    body("\"MALL_A\"", "null", lines(1)),
                    body("\"MALL_A\"", "\"\"", lines(1)),
                    body("\"MALL_A\"", "\"   \"", lines(1)),
                    body("\"MALL_A\"", "\"\u3000\"", lines(1)),
                    body("\"MALL_A\"", quoted("1".repeat(51)), lines(1)));
        }

        @ParameterizedTest(name = "본문 = {0}")
        @MethodSource("invalidOrderNoBodies")
        @DisplayName("EXT-W3: 주문번호가 없거나 공백뿐이거나 50자를 넘으면 400이고 서비스를 부르지 않는다")
        void receiveWithInvalidOrderNo(String body) throws Exception {
            receive(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.detail").value("요청 값이 올바르지 않습니다."))
                    .andExpect(jsonPath("$.errors[*].field", hasItem("externalOrderNo")));
            verifyNoInteractions(externalOrderService, externalOrderQueryService);
        }

        static Stream<Arguments> invalidLineBodies() {
            return Stream.of(
                    Arguments.of("라인 없음", "lines", "{\"mall\": \"MALL_A\", \"externalOrderNo\": \"A-1\"}"),
                    Arguments.of("라인 null", "lines", body("\"MALL_A\"", "\"A-1\"", "null")),
                    Arguments.of("라인 0개", "lines", body("\"MALL_A\"", "\"A-1\"", "[]")),
                    Arguments.of("라인 101개", "lines", body("\"MALL_A\"", "\"A-1\"", lines(101))),
                    Arguments.of("수량 없음", "lines[0].quantity",
                            bodyWithLine("{\"itemNo\": \"1001\", \"option\": \"6병\", \"itemName\": \"탄산수\"}")),
                    Arguments.of("수량 null", "lines[0].quantity",
                            bodyWithLine(line("\"1001\"", "\"6병\"", "\"탄산수\"", "null"))),
                    Arguments.of("수량 -1", "lines[0].quantity",
                            bodyWithLine(line("\"1001\"", "\"6병\"", "\"탄산수\"", "-1"))),
                    Arguments.of("수량 0", "lines[0].quantity",
                            bodyWithLine(line("\"1001\"", "\"6병\"", "\"탄산수\"", "0"))),
                    Arguments.of("수량 10,001", "lines[0].quantity",
                            bodyWithLine(line("\"1001\"", "\"6병\"", "\"탄산수\"", "10001"))),
                    Arguments.of("두 번째 라인의 수량 0", "lines[1].quantity",
                            bodyWithLine(LINE + "," + line("\"1001\"", "\"6병\"", "\"탄산수\"", "0"))),
                    Arguments.of("상품명 없음", "lines[0].itemName",
                            bodyWithLine("{\"itemNo\": \"1001\", \"option\": \"6병\", \"quantity\": 2}")),
                    Arguments.of("상품명 null", "lines[0].itemName",
                            bodyWithLine(line("\"1001\"", "\"6병\"", "null", "2"))),
                    Arguments.of("상품명 빈 문자열", "lines[0].itemName",
                            bodyWithLine(line("\"1001\"", "\"6병\"", "\"\"", "2"))),
                    Arguments.of("상품명 공백", "lines[0].itemName",
                            bodyWithLine(line("\"1001\"", "\"6병\"", "\"   \"", "2"))),
                    Arguments.of("상품명 전각 공백", "lines[0].itemName",
                            bodyWithLine(line("\"1001\"", "\"6병\"", "\"\u3000\"", "2"))),
                    Arguments.of("상품명 201자", "lines[0].itemName",
                            bodyWithLine(line("\"1001\"", "\"6병\"", quoted("가".repeat(201)), "2"))),
                    Arguments.of("상품번호 51자", "lines[0].itemNo",
                            bodyWithLine(line(quoted("1".repeat(51)), "\"6병\"", "\"탄산수\"", "2"))),
                    Arguments.of("옵션 201자", "lines[0].option",
                            bodyWithLine(line("\"1001\"", quoted("가".repeat(201)), "\"탄산수\"", "2"))));
        }

        @ParameterizedTest(name = "{0} → {1}")
        @MethodSource("invalidLineBodies")
        @DisplayName("EXT-W4: 라인 값이 틀리면 400이고 errors에 그 필드가 있으며 서비스를 부르지 않는다")
        void receiveWithInvalidLine(String name, String field, String body) throws Exception {
            receive(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.detail").value("요청 값이 올바르지 않습니다."))
                    .andExpect(jsonPath("$.errors[*].field", hasItem(field)));
            verifyNoInteractions(externalOrderService, externalOrderQueryService);
        }

        @Test
        @DisplayName("EXT-W9: lines에 null이 들어 있으면 400이고 errors에 lines[0]이 있으며 서비스를 부르지 않는다")
        void receiveWithNullLine() throws Exception {
            receive(bodyWithLine("null"))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.detail").value("요청 값이 올바르지 않습니다."))
                    .andExpect(jsonPath("$.errors[*].field", hasItem("lines[0]")));
            verifyNoInteractions(externalOrderService, externalOrderQueryService);
        }

        static Stream<Arguments> tooLongWithSpaceBodies() {
            return Stream.of(
                    Arguments.of("주문번호 50자", "externalOrderNo",
                            body("\"MALL_A\"", quoted("1".repeat(50) + " "), lines(1))),
                    Arguments.of("상품번호 50자", "lines[0].itemNo",
                            bodyWithLine(line(quoted("1".repeat(50) + " "), "\"6병\"", "\"탄산수\"", "2"))),
                    Arguments.of("옵션 200자", "lines[0].option",
                            bodyWithLine(line("\"1001\"", quoted("가".repeat(200) + " "), "\"탄산수\"", "2"))),
                    Arguments.of("상품명 200자", "lines[0].itemName",
                            bodyWithLine(line("\"1001\"", "\"6병\"", quoted("가".repeat(200) + " "), "2"))));
        }

        @ParameterizedTest(name = "{0} + 공백 → {1}")
        @MethodSource("tooLongWithSpaceBodies")
        @DisplayName("EXT 계약: HTTP 길이는 받은 그대로 세어, 공백까지 합쳐 한도를 넘으면 400이고 서비스를 부르지 않는다")
        void receiveWithTooLongValueIncludingSpace(String name, String field, String body) throws Exception {
            receive(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.errors[*].field", hasItem(field)));
            verifyNoInteractions(externalOrderService, externalOrderQueryService);
        }

        @Test
        @DisplayName("EXT-W5: 수량이 2.5면 2로 잘라 받지 않고 400이며 서비스를 부르지 않는다")
        void receiveWithDecimalQuantity() throws Exception {
            receive(bodyWithLine(line("\"1001\"", "\"6병\"", "\"탄산수\"", "2.5")))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
            verifyNoInteractions(externalOrderService, externalOrderQueryService);
        }

        @ParameterizedTest(name = "이유 = {0}")
        @ValueSource(strings = {"상품번호가 필요합니다.", "상품번호를 받지 않는 몰입니다."})
        @DisplayName("EXT-W6: InvalidExternalOrderException이면 400이고 detail은 예외 메시지다")
        void receiveInvalidOrder(String reason) throws Exception {
            given(externalOrderService.receive(any(), any(), any()))
                    .willThrow(new InvalidExternalOrderException(reason));

            receive(bodyWithLine(LINE))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.detail").value(reason));
        }

        @Test
        @DisplayName("EXT-W7: 같은 주문번호로 내용이 다르면 409이고 detail은 정해진 문구다")
        void receiveMismatchedOrder() throws Exception {
            // 409의 detail에는 예외 메시지를 쓰지 않는다(스펙 005).
            given(externalOrderService.receive(any(), any(), any()))
                    .willThrow(new ExternalOrderMismatchException("mall=MALL_A, externalOrderNo=A-1"));

            receive(bodyWithLine(LINE))
                    .andExpect(status().isConflict())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(409))
                    .andExpect(jsonPath("$.detail").value("같은 주문번호로 내용이 다른 주문이 이미 있습니다."));
        }
    }

    @Nested
    class 조회 {

        @Test
        @DisplayName("EXT-W8: 외부 주문을 조회하면 200과 받은 시각, 라인까지 준다")
        void getExternalOrder() throws Exception {
            ExternalOrder order = externalOrder(1L, ExternalOrderStatus.WAITING, null);
            given(externalOrderQueryService.get(1L)).willReturn(order);

            mockMvc.perform(get("/external-orders/1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.externalOrderId").value(1))
                    .andExpect(jsonPath("$.mall").value("MALL_A"))
                    .andExpect(jsonPath("$.externalOrderNo").value("A-1"))
                    .andExpect(jsonPath("$.status").value("WAITING"))
                    .andExpect(jsonPath("$.orderId").value(nullValue()))
                    .andExpect(jsonPath("$.receivedAt").value("2026-12-25T00:30:00Z"))
                    .andExpect(jsonPath("$.lines", hasSize(2)))
                    .andExpect(jsonPath("$.lines[0].itemNo").value("1001"))
                    .andExpect(jsonPath("$.lines[0].option").value("6병"))
                    .andExpect(jsonPath("$.lines[0].itemName").value("[특가] 탄산수"))
                    .andExpect(jsonPath("$.lines[0].quantity").value(2))
                    .andExpect(jsonPath("$.lines[1].itemNo").value("2002"))
                    .andExpect(jsonPath("$.lines[1].option").value(""));
        }

        @Test
        @DisplayName("EXT-W8: 없는 외부 주문을 조회하면 404")
        void getUnknownExternalOrder() throws Exception {
            given(externalOrderQueryService.get(99L))
                    .willThrow(new ExternalOrderNotFoundException("externalOrderId=99"));

            mockMvc.perform(get("/external-orders/99"))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(404));
        }
    }
}
