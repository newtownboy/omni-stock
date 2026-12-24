package com.omnistock.product.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.omnistock.product.domain.Product;
import com.omnistock.product.domain.ProductStatus;
import com.omnistock.support.DbFixture;
import com.omnistock.support.TestcontainersConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * 스펙: docs/specs/007-external-order.md (상품 조회, 검색)
 * 상품은 SQL로 넣는다. 등록 기능이 깨져도 검색 테스트는 따로 판단할 수 있다.
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, DbFixture.class})
class ProductQueryServiceTest {

    @Autowired
    ProductQueryService productQueryService;

    @Autowired
    DbFixture db;

    @BeforeEach
    void setUp() {
        db.clear();
    }

    private List<String> searchNames(String keyword) {
        return productQueryService.search(keyword).stream().map(Product::name).toList();
    }

    private List<Long> searchIds(String keyword) {
        return productQueryService.search(keyword).stream().map(Product::id).toList();
    }

    @Test
    @DisplayName("CAT 계약: 상품을 ID로 조회한다")
    void getProduct() {
        long productId = db.insertProduct("COFFEE-500", "원두 500g", "ACTIVE");

        Product product = productQueryService.get(productId);

        assertThat(product.id()).isEqualTo(productId);
        assertThat(product.code()).isEqualTo("COFFEE-500");
        assertThat(product.name()).isEqualTo("원두 500g");
        assertThat(product.status()).isEqualTo(ProductStatus.ACTIVE);
    }

    @Test
    @DisplayName("CAT-5: 없는 상품을 조회하면 ProductNotFoundException이 난다")
    void getUnknownProduct() {
        assertThatThrownBy(() -> productQueryService.get(db.nextProductId()))
                .isInstanceOf(ProductNotFoundException.class);
    }

    @ParameterizedTest(name = "검색어 = [{0}]")
    @ValueSource(strings = {"500g 원두", "원두 500g", "  500g   원두  "})
    @DisplayName("CAT-6: 띄어 쓴 단어가 순서와 상관없이 모두 들어 있는 상품만 나온다")
    void searchByAllWords(String keyword) {
        db.insertProduct("P-1", "원두 500g", "ACTIVE");
        db.insertProduct("P-2", "원두 1kg", "ACTIVE");
        db.insertProduct("P-3", "드립백 500g", "ACTIVE");

        assertThat(searchNames(keyword)).containsExactly("원두 500g");
    }

    @Test
    @DisplayName("CAT-12: 단어 사이의 전각 공백과 탭도 공백으로 본다")
    void searchSplitsByFullWidthSpaceAndTab() {
        db.insertProduct("P-1", "원두 500g", "ACTIVE");
        db.insertProduct("P-2", "원두 1kg", "ACTIVE");

        assertThat(searchNames("500g\u3000원두")).as("전각 공백").containsExactly("원두 500g");
        assertThat(searchNames("500g\t원두")).as("탭").containsExactly("원두 500g");
    }

    @Test
    @DisplayName("CAT-12: 전각 공백이나 탭뿐인 검색어는 공백만 있는 검색어와 같다 (CAT-11)")
    void searchWithFullWidthSpaceOrTabOnly() {
        db.insertProduct("P-1", "원두 500g", "ACTIVE");
        db.insertProduct("P-2", "원두 1kg", "ACTIVE");

        assertThat(searchNames("\u3000")).as("전각 공백").containsExactly("원두 1kg", "원두 500g");
        assertThat(searchNames("\t")).as("탭").containsExactly("원두 1kg", "원두 500g");
    }

    @Test
    @DisplayName("CAT-7: 코드로도 찾고 대소문자는 구분하지 않는다")
    void searchByCodeIgnoringCase() {
        db.insertProduct("COFFEE-500", "원두 500g", "ACTIVE");
        db.insertProduct("TEA-100", "녹차 100g", "ACTIVE");

        assertThat(searchNames("coffee")).containsExactly("원두 500g");
    }

    @ParameterizedTest(name = "검색어 = {0}")
    @ValueSource(strings = {"drip", "DRIP", "dRiP"})
    @DisplayName("CAT-7: 이름도 대소문자를 구분하지 않는다")
    void searchByNameIgnoringCase(String keyword) {
        db.insertProduct("P-1", "Drip Bag", "ACTIVE");
        db.insertProduct("P-2", "원두 500g", "ACTIVE");

        assertThat(searchNames(keyword)).containsExactly("Drip Bag");
    }

    @Test
    @DisplayName("CAT-7: 단어마다 이름이나 코드 중 한 곳에 있으면 된다")
    void searchWordsAcrossNameAndCode() {
        db.insertProduct("COFFEE-500", "원두 500g", "ACTIVE");
        db.insertProduct("COFFEE-DRIP", "드립백", "ACTIVE");
        db.insertProduct("BEAN-1", "원두 1kg", "ACTIVE");

        assertThat(searchNames("원두 coffee")).containsExactly("원두 500g");
    }

    @Test
    @DisplayName("CAT-8: 단종 상품은 검색에 나오지 않는다")
    void searchExcludesDiscontinued() {
        db.insertProduct("COFFEE-500", "원두 500g", "ACTIVE");
        db.insertProduct("COFFEE-1000", "원두 1kg", "DISCONTINUED");

        assertThat(searchNames("원두")).containsExactly("원두 500g");
        assertThat(searchNames("coffee")).containsExactly("원두 500g");
    }

    static Stream<Arguments> likeSpecialCharacters() {
        return Stream.of(
                Arguments.of("100%", "과즙 100%", "과즙 1000ml"),
                Arguments.of("%", "과즙 100%", "과즙 1000ml"),
                Arguments.of("가_나", "가_나", "가다나"),
                Arguments.of("_", "가_나", "가다나"),
                Arguments.of("가\\나", "가\\나", "가나"),
                Arguments.of("\\", "가\\나", "가나"));
    }

    @ParameterizedTest(name = "검색어 = {0}")
    @MethodSource("likeSpecialCharacters")
    @DisplayName("CAT-9: %, _, \\는 글자 그대로 찾는다")
    void searchTreatsLikeCharactersLiterally(String keyword, String matching, String notMatching) {
        db.insertProduct("P-1", matching, "ACTIVE");
        db.insertProduct("P-2", notMatching, "ACTIVE");

        assertThat(searchNames(keyword)).containsExactly(matching);
    }

    @Test
    @DisplayName("CAT-10: 맞는 상품이 51개면 이름순으로 50개까지 나온다")
    void searchIsSortedByNameAndLimited() {
        // 이름 역순으로 넣어 ID순과 이름순을 다르게 한다.
        for (int i = 51; i >= 1; i--) {
            db.insertProduct("P-%02d".formatted(i), "원두 %02d".formatted(i), "ACTIVE");
        }

        List<String> expected = IntStream.rangeClosed(1, 50).mapToObj("원두 %02d"::formatted).toList();
        assertThat(searchNames("원두")).containsExactlyElementsOf(expected);
    }

    @Test
    @DisplayName("CAT-10: 이름이 같으면 ID순으로 50개까지 나온다")
    void searchIsSortedByIdWhenNamesAreEqual() {
        // 코드 역순으로 넣어 코드순과 ID순을 다르게 한다.
        List<Long> ids = new ArrayList<>();
        for (int i = 51; i >= 1; i--) {
            ids.add(db.insertProduct("P-%02d".formatted(i), "원두 500g", "ACTIVE"));
        }

        assertThat(searchIds("원두")).containsExactlyElementsOf(ids.subList(0, 50));
    }

    @ParameterizedTest(name = "검색어 = [{0}]")
    @NullSource
    @ValueSource(strings = {"", " ", "   "})
    @DisplayName("CAT-11: 검색어가 없거나 공백뿐이면 ACTIVE 상품 전체가 이름순, ID순으로 나온다")
    void searchWithoutKeyword(String keyword) {
        long third = db.insertProduct("P-9", "다", "ACTIVE");
        long secondA = db.insertProduct("P-8", "나", "ACTIVE");
        long secondB = db.insertProduct("P-7", "나", "ACTIVE");
        long first = db.insertProduct("P-6", "가", "ACTIVE");
        db.insertProduct("P-5", "가", "DISCONTINUED");

        assertThat(searchIds(keyword)).containsExactly(first, secondA, secondB, third);
    }

    @ParameterizedTest(name = "검색어 = [{0}]")
    @NullSource
    @ValueSource(strings = "   ")
    @DisplayName("CAT-11: 검색어가 없거나 공백뿐이어도 50개까지만 나온다")
    void searchWithoutKeywordIsLimited(String keyword) {
        for (int i = 51; i >= 1; i--) {
            db.insertProduct("P-%02d".formatted(i), "원두 %02d".formatted(i), "ACTIVE");
        }

        List<String> expected = IntStream.rangeClosed(1, 50).mapToObj("원두 %02d"::formatted).toList();
        assertThat(searchNames(keyword)).containsExactlyElementsOf(expected);
    }
}
