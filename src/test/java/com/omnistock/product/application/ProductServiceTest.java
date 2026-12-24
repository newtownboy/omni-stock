package com.omnistock.product.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.omnistock.product.domain.Product;
import com.omnistock.product.domain.ProductStatus;
import com.omnistock.support.DbFixture;
import com.omnistock.support.TestcontainersConfiguration;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * 스펙: docs/specs/007-external-order.md (상품 등록, 단종)
 * 테스트에 @Transactional을 붙이지 않는다. 커밋된 결과를 SQL로 직접 확인한다.
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, DbFixture.class})
class ProductServiceTest {

    @Autowired
    ProductService productService;

    @Autowired
    DbFixture db;

    @BeforeEach
    void setUp() {
        db.clear();
    }

    @Test
    @DisplayName("CAT-1: 등록하면 상품이 ACTIVE로 저장되고 같은 ID로 수량 0인 재고가 생긴다")
    void register() {
        Product product = productService.register("COFFEE-500", "원두 500g");

        assertThat(product.id()).isNotNull();
        assertThat(product.code()).isEqualTo("COFFEE-500");
        assertThat(product.name()).isEqualTo("원두 500g");
        assertThat(product.status()).isEqualTo(ProductStatus.ACTIVE);
        assertThat(db.product(product.id()))
                .containsEntry("code", "COFFEE-500")
                .containsEntry("name", "원두 500g")
                .containsEntry("status", "ACTIVE");
        assertThat(db.stockQuantity(product.id())).isZero();
        assertThat(db.productCount()).isEqualTo(1);
        assertThat(db.stockCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("CAT 계약: 코드 30자, 이름 100자까지 저장된다")
    void registerWithMaxLength() {
        String code = "A".repeat(30);
        String name = "가".repeat(100);

        Product product = productService.register(code, name);

        assertThat(db.product(product.id())).containsEntry("code", code).containsEntry("name", name);
    }

    @Test
    @DisplayName("CAT 계약: 이름은 앞뒤 공백을 빼고 저장한다")
    void registerStripsName() {
        Product product = productService.register("COFFEE-500", "  원두 500g ");

        assertThat(db.product(product.id())).containsEntry("name", "원두 500g");
    }

    @Test
    @DisplayName("CAT-13: 이름 앞뒤에 전각 공백을 붙여 등록하면 공백을 빼고 저장한다")
    void registerStripsFullWidthSpace() {
        Product product = productService.register("COFFEE-500", "\u3000원두 500g\u3000");

        assertThat(product.name()).isEqualTo("원두 500g");
        assertThat(db.product(product.id())).containsEntry("name", "원두 500g");
    }

    @Test
    @DisplayName("CAT-2: 이미 있는 코드로 등록하면 예외가 나고 상품과 재고가 늘지 않는다")
    void registerDuplicateCode() {
        Product existing = productService.register("COFFEE-500", "원두 500g");

        assertThatThrownBy(() -> productService.register("COFFEE-500", "다른 이름"))
                .isInstanceOf(DuplicateProductCodeException.class);
        assertThat(db.productCount()).isEqualTo(1);
        assertThat(db.stockCount()).isEqualTo(1);
        assertThat(db.product(existing.id())).containsEntry("name", "원두 500g");
    }

    @RepeatedTest(5)
    @DisplayName("CAT-3: 같은 코드로 동시에 10번 등록하면 1건만 성공하고 9건은 DuplicateProductCodeException이다")
    void registerConcurrently() throws Exception {
        int count = 10;
        ExecutorService executor = Executors.newFixedThreadPool(count);
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        List<Product> registered = new ArrayList<>();
        List<Throwable> failures = new ArrayList<>();

        try {
            List<Future<Product>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return productService.register("COFFEE-500", "원두 500g");
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).as("모두 출발 준비").isTrue();
            start.countDown();

            // 전체 대기를 60초로 제한한다.
            executor.shutdown();
            assertThat(executor.awaitTermination(60, TimeUnit.SECONDS)).as("60초 안에 모두 끝남").isTrue();
            for (Future<Product> future : futures) {
                try {
                    registered.add(future.get());
                } catch (ExecutionException e) {
                    failures.add(e.getCause());
                }
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(failures).hasSize(9).hasOnlyElementsOfType(DuplicateProductCodeException.class);
        assertThat(registered).hasSize(1);
        assertThat(db.productCount()).isEqualTo(1);
        assertThat(db.stockCount()).isEqualTo(1);
        assertThat(db.stockQuantity(registered.getFirst().id())).isZero();
    }

    @Test
    @DisplayName("CAT 계약: 코드 중복이 아닌 제약 위반은 중복 예외로 바꾸지 않고, 상품도 저장하지 않는다")
    void registerWithOtherConstraintViolation() {
        // 다음 상품 ID의 재고 행을 미리 넣어 재고 PK를 충돌시킨다.
        long nextId = db.nextProductId();
        db.insertStock(nextId, 7);

        Throwable thrown = catchThrowable(() -> productService.register("COFFEE-500", "원두 500g"));

        assertThat(thrown).isNotNull().isNotInstanceOf(DuplicateProductCodeException.class);
        // 의도한 재고 PK 충돌 때문에 실패했는지 본다.
        assertThat(thrown).rootCause()
                .isInstanceOf(SQLIntegrityConstraintViolationException.class)
                .hasMessageContaining("stock.PRIMARY");
        assertThat(db.productCount()).isZero();
        assertThat(db.stockCount()).isEqualTo(1);
        assertThat(db.stockQuantity(nextId)).isEqualTo(7);
    }

    @Test
    @DisplayName("CAT-4: 두 번 단종해도 예외 없이 DISCONTINUED이고 재고 행은 그대로다")
    void discontinueTwice() {
        long productId = db.insertProduct("COFFEE-500", "원두 500g", "ACTIVE");
        db.insertStock(productId, 7);

        for (int i = 0; i < 2; i++) {
            Product product = productService.discontinue(productId);

            assertThat(product.id()).isEqualTo(productId);
            assertThat(product.status()).isEqualTo(ProductStatus.DISCONTINUED);
            assertThat(db.product(productId)).containsEntry("status", "DISCONTINUED");
            assertThat(db.stockQuantity(productId)).isEqualTo(7);
        }
    }

    @Test
    @DisplayName("CAT-5: 없는 상품을 단종 처리하면 ProductNotFoundException이 난다")
    void discontinueUnknownProduct() {
        assertThatThrownBy(() -> productService.discontinue(db.nextProductId()))
                .isInstanceOf(ProductNotFoundException.class);
    }
}
