package com.omnistock.stock.web;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.omnistock.stock.application.StockNotFoundException;
import com.omnistock.stock.application.StockQueryService;
import com.omnistock.stock.domain.Stock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 스펙: docs/specs/005-api.md
 */
@WebMvcTest(StockController.class)
class StockControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    StockQueryService stockQueryService;

    @Test
    @DisplayName("API-13: 재고를 조회하면 200과 상품 ID, 수량을 준다")
    void getStock() throws Exception {
        given(stockQueryService.get(1L)).willReturn(new Stock(1L, 7));

        mockMvc.perform(get("/stocks/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(1))
                .andExpect(jsonPath("$.quantity").value(7));
    }

    @Test
    @DisplayName("API-14: 없는 재고면 404")
    void getUnknownStock() throws Exception {
        given(stockQueryService.get(99L)).willThrow(new StockNotFoundException("재고가 존재하지 않습니다. productId=99"));

        mockMvc.perform(get("/stocks/99"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404));
    }
}
