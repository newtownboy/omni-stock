package com.omnistock.support;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 테스트용 SQL 헬퍼. JPA 매핑을 거치지 않고 DB에 실제로 저장된 값을 읽는다.
 */
public class DbFixture {

    private final JdbcTemplate jdbc;

    public DbFixture(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void clear() {
        jdbc.update("delete from order_line");
        jdbc.update("delete from orders");
        jdbc.update("delete from stock");
    }

    public void insertStock(long productId, int quantity) {
        jdbc.update("insert into stock (product_id, quantity) values (?, ?)", productId, quantity);
    }

    public int stockQuantity(long productId) {
        return jdbc.queryForObject("select quantity from stock where product_id = ?", Integer.class, productId);
    }

    public String orderStatus(long orderId) {
        return jdbc.queryForObject("select status from orders where id = ?", String.class, orderId);
    }

    public int orderCount() {
        return jdbc.queryForObject("select count(*) from orders", Integer.class);
    }

    /** [productId, quantity] 목록을 line_no 순서로 반환한다. */
    public List<List<Number>> orderLines(long orderId) {
        return jdbc.queryForList(
                        "select product_id, quantity from order_line where order_id = ? order by line_no", orderId)
                .stream()
                .map(row -> List.of((Number) row.get("product_id"), (Number) row.get("quantity")))
                .toList();
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }
}
