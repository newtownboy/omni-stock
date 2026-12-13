package com.omnistock.order.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.omnistock.order.domain.OrderLine;
import com.omnistock.support.DbFixture;
import com.omnistock.support.TestcontainersConfiguration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * 스펙: docs/specs/004-concurrency.md
 * 측정 조건: MySQL 8.4(Testcontainers), REPEATABLE READ, HikariCP 기본 풀 10개.
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, DbFixture.class})
class OrderConcurrencyTest {

    @Autowired
    OrderService orderService;

    @Autowired
    DbFixture db;

    @BeforeEach
    void setUp() {
        db.clear();
    }

    @RepeatedTest(5)
    @DisplayName("CON-1: 같은 주문을 동시에 두 번 취소해도 재고는 한 번만 복원된다")
    void cancelConcurrently() throws InterruptedException {
        db.insertStock(1L, 10);
        db.insertStock(2L, 10);
        Long orderA = orderService.place(List.of(new OrderLine(1L, 3)));
        orderService.place(List.of(new OrderLine(1L, 2)));
        // 재고(1:5). 주문A를 두 번 취소하는 동안 주문B와 상관없는 상품2도 같이 건드리지 않는다.

        Result result = runConcurrently(2, i -> orderService.cancel(orderA));

        int stock = db.stockQuantity(1L);
        System.out.printf("[CON-1] 성공=%d, 실패=%s, 최종 재고(1)=%d, 주문A 상태=%s%n",
                result.success(), result.failures(), stock, db.orderStatus(orderA));
        assertThat(stock).isEqualTo(8);
    }

    @RepeatedTest(3)
    @DisplayName("CON-2: 재고 10개에 1개씩 100건을 동시에 주문하면 10건만 성공하고 초과 판매가 없다")
    void placeConcurrently() throws InterruptedException {
        db.insertStock(1L, 10);

        Result result = runConcurrently(100, i -> orderService.place(List.of(new OrderLine(1L, 1))));

        int stock = db.stockQuantity(1L);
        int orders = db.orderCount();
        System.out.printf("[CON-2] 성공=%d, 실패=%s, 최종 재고=%d, 저장된 주문=%d, 초과 판매=%d%n",
                result.success(), result.failures(), stock, orders, Math.max(0, orders - 10));
        assertThat(result.success()).isEqualTo(10);
        assertThat(orders).isEqualTo(10);
        assertThat(stock).isZero();
    }

    private Result runConcurrently(int count, Task task) throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(count);
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(count);
        AtomicInteger success = new AtomicInteger();
        Map<String, AtomicInteger> failures = new ConcurrentHashMap<>();

        for (int i = 0; i < count; i++) {
            int index = i;
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    task.run(index);
                    success.incrementAndGet();
                } catch (Exception e) {
                    failures.computeIfAbsent(e.getClass().getSimpleName(), k -> new AtomicInteger()).incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }

        ready.await();
        start.countDown();
        assertThat(done.await(60, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();
        return new Result(success.get(), Map.copyOf(failures));
    }

    @FunctionalInterface
    interface Task {
        void run(int index) throws Exception;
    }

    record Result(int success, Map<String, AtomicInteger> failures) {
    }
}
