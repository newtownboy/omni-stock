package com.omnistock.support;

import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.ConnectionCallback;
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
        jdbc.update("delete from external_order_line");
        jdbc.update("delete from external_order");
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

    /** 라인 없이 주문만 넣는다. */
    public long insertOrder(String status) {
        jdbc.update("insert into orders (status) values (?)", status);
        return jdbc.queryForObject("select max(id) from orders", Long.class);
    }

    /** 라인 없이 WAITING인 외부 주문만 넣는다. */
    public long insertExternalOrder(String mall, String externalOrderNo) {
        jdbc.update("""
                insert into external_order (mall, external_order_no, status, received_at)
                values (?, ?, 'WAITING', utc_timestamp(6))
                """, mall, externalOrderNo);
        return jdbc.queryForObject(
                "select id from external_order where mall = ? and external_order_no = ?",
                Long.class, mall, externalOrderNo);
    }

    public void insertExternalOrderLine(long externalOrderId, int lineNo, int quantity) {
        jdbc.update("""
                insert into external_order_line
                    (external_order_id, line_no, item_no, option_name, item_name, quantity)
                values (?, ?, '1001', '', '테스트 상품', ?)
                """, externalOrderId, lineNo, quantity);
    }

    /** 외부 주문이 없는 라인을 넣는다. 이 연결에서만 외래키 검사를 잠깐 끈다. */
    public void insertOrphanExternalOrderLine(long externalOrderId, int lineNo) {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("set foreign_key_checks = 0");
                try {
                    statement.executeUpdate("""
                            insert into external_order_line
                                (external_order_id, line_no, item_no, option_name, item_name, quantity)
                            values (%d, %d, '1001', '', '테스트 상품', 1)
                            """.formatted(externalOrderId, lineNo));
                } finally {
                    statement.execute("set foreign_key_checks = 1");
                }
            }
            return null;
        });
    }

    public int externalOrderCount() {
        return jdbc.queryForObject("select count(*) from external_order", Integer.class);
    }

    public int externalOrderLineCount() {
        return jdbc.queryForObject("select count(*) from external_order_line", Integer.class);
    }

    /** mall, external_order_no, status, order_id 컬럼을 반환한다. */
    public Map<String, Object> externalOrder(long externalOrderId) {
        return jdbc.queryForMap(
                "select mall, external_order_no, status, order_id from external_order where id = ?", externalOrderId);
    }

    /** DB에 적힌 시각을 UTC로 보고 읽는다. 드라이버의 시간대 변환을 타지 않게 문자열로 가져온다. */
    public Instant externalOrderReceivedAt(long externalOrderId) {
        return Instant.parse(jdbc.queryForObject(
                "select date_format(received_at, '%Y-%m-%dT%H:%i:%s.%fZ') from external_order where id = ?",
                String.class, externalOrderId));
    }

    /** 라인을 line_no 순서로 반환한다. */
    public List<ExternalOrderLineRow> externalOrderLines(long externalOrderId) {
        return jdbc.query("""
                select item_no, option_name, item_name, quantity from external_order_line
                where external_order_id = ? order by line_no
                """,
                (rs, rowNum) -> new ExternalOrderLineRow(
                        rs.getString("item_no"), rs.getString("option_name"),
                        rs.getString("item_name"), rs.getInt("quantity")),
                externalOrderId);
    }

    /** 다음에 발급될 외부 주문 ID. 구하는 방법은 nextProductId와 같다. */
    public long nextExternalOrderId() {
        long lastId = insertExternalOrder("MALL_A", "NEXT-ID-PROBE");
        jdbc.update("delete from external_order where id = ?", lastId);
        return lastId + 1;
    }

    public record ExternalOrderLineRow(String itemNo, String optionName, String itemName, int quantity) {
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }
}
