package com.omnistock.product.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.fail;

import com.omnistock.product.domain.Product;
import com.omnistock.product.domain.ProductStatus;
import com.omnistock.support.DbFixture;
import com.omnistock.support.TestcontainersConfiguration;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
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

    @Autowired
    DataSource dataSource;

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
        ExecutorService executor = Executors.newFixedThreadPool(10);
        Registrations result;
        try {
            result = collect(executor, startRegistrations(executor, 10));
        } finally {
            stop(executor);
        }

        assertOnlyOneRegistered(result, 9);
    }

    @Test
    @DisplayName("CAT-14: 먼저 넣은 트랜잭션이 롤백되면 기다리던 5건 중 1건만 성공하고 4건은 DuplicateProductCodeException이다")
    void registerWhenFirstInsertRollsBack() throws Exception {
        // 풀 10개 중 최소 7개를 쓴다: 먼저 넣은 트랜잭션 1, 등록 5, 대기 확인 1
        ExecutorService executor = Executors.newFixedThreadPool(5);
        Registrations result;
        try (Connection first = dataSource.getConnection()) {
            List<Future<Product>> futures;
            first.setAutoCommit(false);
            try {
                insertProduct(first);
                futures = startRegistrations(executor, 5);
                awaitBlockedInserts(5);
            } finally {
                first.rollback();
            }
            result = collect(executor, futures);
        } finally {
            stop(executor);
        }

        assertOnlyOneRegistered(result, 4);
    }

    private void insertProduct(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "insert into product (code, name, status) values ('COFFEE-500', '먼저 넣은 상품', 'ACTIVE')")) {
            statement.setQueryTimeout(5);
            assertThat(statement.executeUpdate()).isEqualTo(1);
        }
    }

    /**
     * 상품 INSERT가 count건 막혀 있을 때까지 최대 10초 기다린다.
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
        fail("10초 안에 상품 INSERT %d건이 기다리는 상태가 되지 않았다. 마지막으로 본 연결=%s", count, previous);
    }

    private Set<Long> insertingConnectionIds() {
        return Set.copyOf(db.jdbc().queryForList("""
                select id from information_schema.processlist
                where db = database() and command in ('Query', 'Execute') and lower(info) like 'insert%product%'
                """, Long.class));
    }

    /** 같은 코드의 등록 count건을 동시에 출발시킨다. */
    private List<Future<Product>> startRegistrations(ExecutorService executor, int count) throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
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
        return futures;
    }

    /** 전체 대기를 60초로 제한하고 성공과 예외를 모은다. */
    private Registrations collect(ExecutorService executor, List<Future<Product>> futures)
            throws InterruptedException {
        executor.shutdown();
        assertThat(executor.awaitTermination(60, TimeUnit.SECONDS)).as("60초 안에 모두 끝남").isTrue();

        List<Product> registered = new ArrayList<>();
        List<Throwable> failures = new ArrayList<>();
        for (Future<Product> future : futures) {
            try {
                registered.add(future.get());
            } catch (ExecutionException e) {
                failures.add(e.getCause());
            }
        }
        return new Registrations(registered, failures);
    }

    /** 실패해도 남은 등록이 다음 테스트에 끼어들지 않게 잠시 기다린다. */
    private void stop(ExecutorService executor) throws InterruptedException {
        executor.shutdownNow();
        executor.awaitTermination(10, TimeUnit.SECONDS);
    }

    private void assertOnlyOneRegistered(Registrations result, int duplicates) {
        assertThat(result.failures()).hasSize(duplicates).hasOnlyElementsOfType(DuplicateProductCodeException.class);
        assertThat(result.registered()).hasSize(1);
        assertThat(db.productCount()).isEqualTo(1);
        assertThat(db.stockCount()).isEqualTo(1);
        assertThat(db.stockQuantity(result.registered().getFirst().id())).isZero();
    }

    private record Registrations(List<Product> registered, List<Throwable> failures) {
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
