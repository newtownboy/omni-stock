package com.omnistock.order.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.omnistock.support.DbFixture;
import com.omnistock.support.SqlRecorder;
import com.omnistock.support.TestcontainersConfiguration;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * 재고 락 방식별로 도는 테스트의 공통 설정.
 * 하위 클래스는 @TestPropertySource로 omni-stock.stock-lock.strategy만 정한다.
 * 같은 방식끼리 스프링 컨텍스트를 같이 쓰도록 다른 설정(속성, @Import, @MockitoBean)을 더하지 않는다.
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, DbFixture.class, SqlRecorder.class})
abstract class StockLockTestBase {

    @Autowired
    OrderService orderService;

    @Autowired
    DbFixture db;

    @Autowired
    SqlRecorder sql;

    @Autowired
    DataSource dataSource;

    @BeforeEach
    void setUp() {
        db.clear();
        sql.clear();
    }

    /**
     * 주문의 첫 재고 UPDATE가 나가기 직전에 다른 트랜잭션이 재고를 1개 줄이고 커밋하게 한다.
     * 이 시점이면 주문은 재고를 이미 읽었으므로 낙관적 락 충돌이 반드시 한 번 난다.
     */
    void conflictOnFirstStockUpdate(long productId) {
        sql.beforeNextStockUpdate(() -> decreaseStockInAnotherTransaction(productId));
    }

    // JdbcTemplate은 진행 중인 주문 트랜잭션의 커넥션을 그대로 쓰므로 커넥션을 직접 얻는다.
    private void decreaseStockInAnotherTransaction(long productId) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "update stock set quantity = quantity - 1, version = version + 1 where product_id = ?")) {
            assertThat(connection.getAutoCommit()).isTrue();
            // 주문이 재고 행을 잠근 채라면 여기서 서로 기다리게 되므로 시간을 제한한다.
            statement.setQueryTimeout(5);
            statement.setLong(1, productId);
            assertThat(statement.executeUpdate()).isEqualTo(1);
        } catch (SQLException e) {
            throw new IllegalStateException("다른 트랜잭션이 재고를 줄이지 못했다", e);
        }
    }

    Result runConcurrently(int count, Task task) throws InterruptedException {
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
