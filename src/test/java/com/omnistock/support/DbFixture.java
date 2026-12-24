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
        jdbc.update("delete from product");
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

    public int stockCount() {
        return jdbc.queryForObject("select count(*) from stock", Integer.class);
    }

    /** 상품만 넣는다. 재고 행은 만들지 않는다. */
    public long insertProduct(String code, String name, String status) {
        jdbc.update("insert into product (code, name, status) values (?, ?, ?)", code, name, status);
        return jdbc.queryForObject("select id from product where code = ?", Long.class, code);
    }

    public int productCount() {
        return jdbc.queryForObject("select count(*) from product", Integer.class);
    }

    /** code, name, status 컬럼을 반환한다. */
    public Map<String, Object> product(long productId) {
        return jdbc.queryForMap("select code, name, status from product where id = ?", productId);
    }

    /** 다음에 발급될 상품 ID. 행을 지워도 auto_increment 값은 되돌아가지 않으므로 하나 넣었다 지워서 구한다. */
    public long nextProductId() {
        long lastId = insertProduct("NEXT-ID-PROBE", "ID 확인용", "ACTIVE");
        jdbc.update("delete from product where id = ?", lastId);
        return lastId + 1;
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }
}
