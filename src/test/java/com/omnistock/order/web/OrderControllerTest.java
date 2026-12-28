package com.omnistock.order.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.omnistock.order.application.OrderNotFoundException;
import com.omnistock.order.application.OrderService;
import com.omnistock.order.domain.InvalidOrderException;
import com.omnistock.order.domain.OrderLine;
import com.omnistock.stock.application.StockConflictException;
import com.omnistock.stock.domain.InsufficientStockException;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 스펙: docs/specs/005-api.md, docs/specs/006-stock-lock-strategy.md (LOCK-8),
 * docs/specs/007-external-order.md (EXT-W5)
 * 서비스는 목으로 두고, 요청 검증과 예외 → HTTP 응답 변환만 본다.
 */
@WebMvcTest(OrderController.class)
class OrderControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    OrderService orderService;

    private ResultActions placeOrder(String body) throws Exception {
        return mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Nested
    class 주문_생성 {

        @Test
        @DisplayName("API-1: 정상 요청이면 201과 주문 ID를 준다")
        void place() throws Exception {
            given(orderService.place(List.of(
                    new OrderLine(1L, 3),
                    new OrderLine(2L, 2))))
                    .willReturn(1L);

            placeOrder("""
                    {"lines": [{"productId": 1, "quantity": 3}, {"productId": 2, "quantity": 2}]}
                    """)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.orderId").value(1));
        }

        @ParameterizedTest(name = "본문 = {0}")
        @ValueSource(strings = {"{}", "{\"lines\": []}", "{\"lines\": null}"})
        @DisplayName("API-2: lines가 없거나 비어 있으면 400이고 서비스를 부르지 않는다")
        void placeWithoutLines(String body) throws Exception {
            placeOrder(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.detail").value("요청 값이 올바르지 않습니다."))
                    .andExpect(jsonPath("$.errors[*].field", hasItem("lines")));
            verifyNoInteractions(orderService);
        }

        @Test
        @DisplayName("API-3: productId가 null이면 400이고 서비스를 부르지 않는다")
        void placeWithNullProductId() throws Exception {
            placeOrder("""
                    {"lines": [{"productId": null, "quantity": 1}]}
                    """)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[*].field", hasItem("lines[0].productId")));
            verifyNoInteractions(orderService);
        }

        @ParameterizedTest(name = "quantity = {0}")
        @ValueSource(strings = {"0", "-1", "null"})
        @DisplayName("API-4: quantity가 0 이하이거나 null이면 400이고 서비스를 부르지 않는다")
        void placeWithInvalidQuantity(String quantity) throws Exception {
            placeOrder("{\"lines\": [{\"productId\": 1, \"quantity\": " + quantity + "}]}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[*].field", hasItem("lines[0].quantity")));
            verifyNoInteractions(orderService);
        }

        @Test
        @DisplayName("API-5: 라인이 101개면 400이고 서비스를 부르지 않는다")
        void placeWithTooManyLines() throws Exception {
            String lines = IntStream.rangeClosed(1, 101)
                    .mapToObj(i -> "{\"productId\": " + i + ", \"quantity\": 1}")
                    .collect(Collectors.joining(","));

            placeOrder("{\"lines\": [" + lines + "]}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[*].field", hasItem("lines")));
            verifyNoInteractions(orderService);
        }

        @ParameterizedTest(name = "본문 = {0}")
        @ValueSource(strings = {"{\"lines\": [", "{\"lines\": [{\"productId\": 1, \"quantity\": \"abc\"}]}"})
        @DisplayName("API-6: JSON이 깨졌거나 타입이 틀리면 400이고, 파서 내부 메시지를 내보내지 않는다")
        void placeWithMalformedJson(String body) throws Exception {
            placeOrder(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(content().string(not(containsString("JSON parse error"))))
                    .andExpect(content().string(not(containsString("jackson"))))
                    .andExpect(content().string(not(containsString("PlaceOrderRequest"))));
            verifyNoInteractions(orderService);
        }

        @Test
        @DisplayName("EXT-W5: quantity가 2.5면 2로 잘라 받지 않고 400이며 서비스를 부르지 않는다")
        void placeWithDecimalQuantity() throws Exception {
            placeOrder("""
                    {"lines": [{"productId": 1, "quantity": 2.5}]}
                    """)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
            verifyNoInteractions(orderService);
        }

        @Test
        @DisplayName("API-7: InvalidOrderException이면 400이고 detail은 예외 메시지다")
        void placeWithInvalidOrder() throws Exception {
            given(orderService.place(any()))
                    .willThrow(new InvalidOrderException("존재하지 않는 상품입니다. productId=99"));

            placeOrder("""
                    {"lines": [{"productId": 99, "quantity": 1}]}
                    """)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.detail").value("존재하지 않는 상품입니다. productId=99"));
        }

        @Test
        @DisplayName("API-8: InsufficientStockException이면 409이고 현재 재고 수량을 내보내지 않는다")
        void placeWithInsufficientStock() throws Exception {
            given(orderService.place(any()))
                    .willThrow(new InsufficientStockException("재고가 부족합니다. productId=1, 요청 수량=3, 현재 재고=2"));

            placeOrder("""
                    {"lines": [{"productId": 1, "quantity": 3}]}
                    """)
                    .andExpect(status().isConflict())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(409))
                    .andExpect(jsonPath("$.detail").value("재고가 부족합니다."))
                    .andExpect(content().string(not(containsString("현재 재고"))));
        }

        @Test
        @DisplayName("LOCK-8: 주문에서 StockConflictException이 나면 503이고 다시 시도하라고 안내한다")
        void placeWithStockConflict() throws Exception {
            given(orderService.place(any()))
                    .willThrow(new StockConflictException("재고 충돌로 시도 횟수를 다 썼습니다."));

            placeOrder("""
                    {"lines": [{"productId": 1, "quantity": 1}]}
                    """)
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(503))
                    .andExpect(jsonPath("$.detail").value("주문이 몰려 처리하지 못했습니다. 잠시 후 다시 시도해 주세요."));
        }
    }

    @Nested
    class 주문_취소 {

        @Test
        @DisplayName("API-9, API-10: 취소하면(이미 취소된 주문도) 200과 CANCELED를 준다")
        void cancel() throws Exception {
            for (int i = 0; i < 2; i++) {
                mockMvc.perform(post("/orders/1/cancel"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.orderId").value(1))
                        .andExpect(jsonPath("$.status").value("CANCELED"));
            }
        }

        @Test
        @DisplayName("API-11: 없는 주문이면 404")
        void cancelUnknownOrder() throws Exception {
            willThrow(new OrderNotFoundException("주문이 존재하지 않습니다. orderId=999"))
                    .given(orderService).cancel(999L);

            mockMvc.perform(post("/orders/999/cancel"))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(404));
        }

        @Test
        @DisplayName("API-12: 주문 ID가 숫자가 아니면 400")
        void cancelWithNonNumericId() throws Exception {
            mockMvc.perform(post("/orders/abc/cancel"))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
            verifyNoInteractions(orderService);
        }

        @Test
        @DisplayName("LOCK-8: 취소에서 StockConflictException이 나면 503이고 다시 시도하라고 안내한다")
        void cancelWithStockConflict() throws Exception {
            willThrow(new StockConflictException("재고 충돌로 시도 횟수를 다 썼습니다."))
                    .given(orderService).cancel(1L);

            mockMvc.perform(post("/orders/1/cancel"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(503))
                    .andExpect(jsonPath("$.detail").value("주문이 몰려 처리하지 못했습니다. 잠시 후 다시 시도해 주세요."));
        }
    }

    @Nested
    class 서버_오류 {

        @Test
        @DisplayName("API-15: 예상 못 한 예외는 500이고 SQL, 예외 클래스 이름, 스택 트레이스를 내보내지 않는다")
        void unexpectedExceptionHidesInternals() throws Exception {
            given(orderService.place(any())).willThrow(new DataIntegrityViolationException(
                    "could not execute statement [insert into orders (status) values (?)]; SQL [insert into orders]"));

            placeOrder("""
                    {"lines": [{"productId": 1, "quantity": 1}]}
                    """)
                    .andExpect(status().isInternalServerError())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.detail").value("서버 오류가 발생했습니다."))
                    .andExpect(content().string(not(containsString("insert"))))
                    .andExpect(content().string(not(containsString("SQL"))))
                    .andExpect(content().string(not(containsString("Exception"))))
                    .andExpect(content().string(not(containsString("org.springframework"))))
                    .andExpect(content().string(not(containsString("at com.omnistock"))));
        }

        @Test
        @DisplayName("API-16: 도메인 전용이 아닌 IllegalStateException은 409가 아니라 500")
        void plainIllegalStateIsServerError() throws Exception {
            given(orderService.place(any())).willThrow(new IllegalStateException("Connection is closed"));

            placeOrder("""
                    {"lines": [{"productId": 1, "quantity": 1}]}
                    """)
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.detail").value("서버 오류가 발생했습니다."));
        }

        @Test
        @DisplayName("API-16: 도메인 전용이 아닌 IllegalArgumentException은 400이 아니라 500")
        void plainIllegalArgumentIsServerError() throws Exception {
            willThrow(new IllegalArgumentException("같은 상품의 재고가 두 개 이상입니다. productId=1"))
                    .given(orderService).cancel(1L);

            mockMvc.perform(post("/orders/1/cancel"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.detail").value("서버 오류가 발생했습니다."));
        }
    }
}
