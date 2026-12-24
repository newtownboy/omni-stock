package com.omnistock.product.web;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.omnistock.product.application.DuplicateProductCodeException;
import com.omnistock.product.application.ProductNotFoundException;
import com.omnistock.product.application.ProductQueryService;
import com.omnistock.product.application.ProductService;
import com.omnistock.product.domain.Product;
import com.omnistock.product.domain.ProductStatus;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 스펙: docs/specs/007-external-order.md (CAT-W1~W7), 에러 형식은 docs/specs/005-api.md
 * 서비스는 목으로 두고, 요청 검증과 예외 → HTTP 응답 변환만 본다.
 */
@WebMvcTest(ProductController.class)
class ProductControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    ProductService productService;

    @MockitoBean
    ProductQueryService productQueryService;

    /** Product에는 ID를 넣을 공개 방법이 없어 목으로 만든다. */
    private static Product product(long id, String code, String name, ProductStatus status) {
        Product product = mock(Product.class);
        given(product.id()).willReturn(id);
        given(product.code()).willReturn(code);
        given(product.name()).willReturn(name);
        given(product.status()).willReturn(status);
        return product;
    }

    private static String body(String code, String name) {
        return "{\"code\": \"" + code + "\", \"name\": \"" + name + "\"}";
    }

    private ResultActions register(String body) throws Exception {
        return mockMvc.perform(post("/products").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Nested
    class 상품_등록 {

        @Test
        @DisplayName("CAT-W1: 정상 요청이면 201과 상품 본문을 준다")
        void registerProduct() throws Exception {
            Product product = product(3L, "COFFEE-500", "원두 500g", ProductStatus.ACTIVE);
            given(productService.register("COFFEE-500", "원두 500g")).willReturn(product);

            register(body("COFFEE-500", "원두 500g"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.productId").value(3))
                    .andExpect(jsonPath("$.code").value("COFFEE-500"))
                    .andExpect(jsonPath("$.name").value("원두 500g"))
                    .andExpect(jsonPath("$.status").value("ACTIVE"));
        }

        static Stream<String> validBodies() {
            return Stream.of(
                    body("A", "원두 500g"),
                    body("A".repeat(30), "원두 500g"),
                    body("COFFEE-500", "가"),
                    body("COFFEE-500", "가".repeat(100)));
        }

        @ParameterizedTest(name = "본문 = {0}")
        @MethodSource("validBodies")
        @DisplayName("CAT-W1: 코드 1자와 30자, 이름 1자와 100자는 201이다")
        void registerWithBoundaryLength(String body) throws Exception {
            Product product = product(3L, "COFFEE-500", "원두 500g", ProductStatus.ACTIVE);
            given(productService.register(any(), any())).willReturn(product);

            register(body).andExpect(status().isCreated());
        }

        static Stream<String> invalidCodeBodies() {
            return Stream.of(
                    "{\"name\": \"원두 500g\"}",
                    "{\"code\": null, \"name\": \"원두 500g\"}",
                    body("", "원두 500g"),
                    body(" ", "원두 500g"),
                    body("A".repeat(31), "원두 500g"),
                    body("coffee-500", "원두 500g"),
                    body("COFFEE_500", "원두 500g"),
                    body("COFFEE 500", "원두 500g"),
                    body("원두-500", "원두 500g"));
        }

        @ParameterizedTest(name = "본문 = {0}")
        @MethodSource("invalidCodeBodies")
        @DisplayName("CAT-W2: 코드가 없거나 [A-Z0-9-] 1~30자가 아니면 400이고 서비스를 부르지 않는다")
        void registerWithInvalidCode(String body) throws Exception {
            register(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.errors[*].field", hasItem("code")));
            verifyNoInteractions(productService, productQueryService);
        }

        static Stream<String> invalidNameBodies() {
            return Stream.of(
                    "{\"code\": \"COFFEE-500\"}",
                    "{\"code\": \"COFFEE-500\", \"name\": null}",
                    body("COFFEE-500", ""),
                    body("COFFEE-500", "   "),
                    body("COFFEE-500", "가".repeat(101)));
        }

        @ParameterizedTest(name = "본문 = {0}")
        @MethodSource("invalidNameBodies")
        @DisplayName("CAT-W3: 이름이 없거나 공백뿐이거나 100자를 넘으면 400이고 서비스를 부르지 않는다")
        void registerWithInvalidName(String body) throws Exception {
            register(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.errors[*].field", hasItem("name")));
            verifyNoInteractions(productService, productQueryService);
        }

        @Test
        @DisplayName("CAT-W3: 이름 길이는 받은 그대로 센다. 앞 공백까지 101자면 400이다")
        void nameLengthIsCountedAsReceived() throws Exception {
            register(body("COFFEE-500", " " + "가".repeat(100)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[*].field", hasItem("name")));
            verifyNoInteractions(productService, productQueryService);
        }

        @Test
        @DisplayName("CAT-W9: 이름이 전각 공백뿐이면 400이고 서비스를 부르지 않는다")
        void registerWithFullWidthSpaceOnlyName() throws Exception {
            register(body("COFFEE-500", "\u3000\u3000"))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.errors[*].field", hasItem("name")));
            verifyNoInteractions(productService, productQueryService);
        }

        @Test
        @DisplayName("CAT-W4: 이미 있는 코드면 409이고 detail은 정해진 문구다")
        void registerDuplicateCode() throws Exception {
            // 409의 detail에는 예외 메시지를 쓰지 않는다(스펙 005).
            given(productService.register(any(), any()))
                    .willThrow(new DuplicateProductCodeException("code=COFFEE-500"));

            register(body("COFFEE-500", "원두 500g"))
                    .andExpect(status().isConflict())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(409))
                    .andExpect(jsonPath("$.detail").value("이미 있는 상품코드입니다."));
        }
    }

    @Nested
    class 상품_조회와_단종 {

        @Test
        @DisplayName("CAT-W5: 상품을 조회하면 200과 상품 본문을 준다")
        void getProduct() throws Exception {
            Product product = product(3L, "COFFEE-500", "원두 500g", ProductStatus.ACTIVE);
            given(productQueryService.get(3L)).willReturn(product);

            mockMvc.perform(get("/products/3"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.productId").value(3))
                    .andExpect(jsonPath("$.code").value("COFFEE-500"))
                    .andExpect(jsonPath("$.name").value("원두 500g"))
                    .andExpect(jsonPath("$.status").value("ACTIVE"));
        }

        @Test
        @DisplayName("CAT-W5: 없는 상품을 조회하면 404")
        void getUnknownProduct() throws Exception {
            given(productQueryService.get(99L)).willThrow(new ProductNotFoundException("productId=99"));

            mockMvc.perform(get("/products/99"))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(404));
        }

        @Test
        @DisplayName("CAT-W5: 단종 처리하면 200과 DISCONTINUED인 상품 본문을 준다")
        void discontinue() throws Exception {
            Product product = product(3L, "COFFEE-500", "원두 500g", ProductStatus.DISCONTINUED);
            given(productService.discontinue(3L)).willReturn(product);

            mockMvc.perform(post("/products/3/discontinue"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.productId").value(3))
                    .andExpect(jsonPath("$.code").value("COFFEE-500"))
                    .andExpect(jsonPath("$.name").value("원두 500g"))
                    .andExpect(jsonPath("$.status").value("DISCONTINUED"));
        }

        @Test
        @DisplayName("CAT-W5: 없는 상품을 단종 처리하면 404")
        void discontinueUnknownProduct() throws Exception {
            given(productService.discontinue(99L)).willThrow(new ProductNotFoundException("productId=99"));

            mockMvc.perform(post("/products/99/discontinue"))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(404));
        }
    }

    @Nested
    class 상품_검색 {

        @Test
        @DisplayName("CAT-W6: 검색하면 200과 상품 본문의 배열을 받은 순서대로 준다")
        void search() throws Exception {
            Product first = product(7L, "COFFEE-1000", "원두 1kg", ProductStatus.ACTIVE);
            Product second = product(3L, "COFFEE-500", "원두 500g", ProductStatus.ACTIVE);
            given(productQueryService.search("원두")).willReturn(List.of(first, second));

            mockMvc.perform(get("/products").param("keyword", "원두"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].productId").value(7))
                    .andExpect(jsonPath("$[0].code").value("COFFEE-1000"))
                    .andExpect(jsonPath("$[0].name").value("원두 1kg"))
                    .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                    .andExpect(jsonPath("$[1].productId").value(3));
        }

        @Test
        @DisplayName("CAT-W6: 맞는 상품이 없으면 200과 빈 배열을 준다")
        void searchWithoutResult() throws Exception {
            given(productQueryService.search("없는상품")).willReturn(List.of());

            mockMvc.perform(get("/products").param("keyword", "없는상품"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(0)));
        }

        @Test
        @DisplayName("CAT-W8: keyword가 없거나 빈 값이어도 200과 검색 결과를 준다")
        void searchWithoutKeyword() throws Exception {
            Product product = product(3L, "COFFEE-500", "원두 500g", ProductStatus.ACTIVE);
            // 서비스에 null을 넘기는지 빈 문자열을 넘기는지는 정하지 않는다.
            given(productQueryService.search(any())).willReturn(List.of(product));

            for (String url : List.of("/products", "/products?keyword=")) {
                mockMvc.perform(get(url))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", hasSize(1)))
                        .andExpect(jsonPath("$[0].productId").value(3));
            }
        }

        @Test
        @DisplayName("CAT-W7: keyword가 100자면 200이다")
        void searchWithMaxLengthKeyword() throws Exception {
            given(productQueryService.search(any())).willReturn(List.of());

            mockMvc.perform(get("/products").param("keyword", "가".repeat(100)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("CAT-W7: keyword가 100자를 넘으면 400이고 서비스를 부르지 않는다")
        void searchWithTooLongKeyword() throws Exception {
            mockMvc.perform(get("/products").param("keyword", "가".repeat(101)))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
            verifyNoInteractions(productService, productQueryService);
        }
    }
}
