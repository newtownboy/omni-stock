package com.omnistock.order.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.omnistock.support.DbFixture;
import com.omnistock.support.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 스펙: docs/specs/005-api.md (API-I1, API-I2)
 * HTTP → 서비스 → MySQL까지 실제로 돌린다. 테스트에 @Transactional을 붙이지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, DbFixture.class})
class OrderApiIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    DbFixture db;

    @BeforeEach
    void setUp() {
        db.clear();
    }

    @Test
    @DisplayName("API-I1: 주문 → 재고 조회 → 취소 → 재취소 → 재고 조회가 HTTP로 이어진다")
    void placeAndCancel() throws Exception {
        db.insertStock(1L, 10);

        String body = mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lines\": [{\"productId\": 1, \"quantity\": 3}]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(body, "$.orderId")).longValue();

        mockMvc.perform(get("/stocks/1"))
                .andExpect(jsonPath("$.quantity").value(7));

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/orders/{id}/cancel", orderId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELED"));
        }

        mockMvc.perform(get("/stocks/1"))
                .andExpect(jsonPath("$.quantity").value(10));
        assertThat(db.orderStatus(orderId)).isEqualTo("CANCELED");
    }

    @Test
    @DisplayName("API-I2: 재고가 부족하면 409 ProblemDetail이고 DB는 그대로다")
    void placeWithInsufficientStock() throws Exception {
        db.insertStock(1L, 2);

        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lines\": [{\"productId\": 1, \"quantity\": 3}]}"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("재고가 부족합니다."));

        assertThat(db.stockQuantity(1L)).isEqualTo(2);
        assertThat(db.orderCount()).isZero();
    }
}
