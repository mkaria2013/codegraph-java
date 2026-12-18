package com.acme.shop.dao;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ReportDao {
    private static final String CUSTOMER_SQL = "select id, email from customers where email = ?";

    private final JdbcTemplate jdbc;

    public ReportDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int countOrders(String status) {
        return jdbc.queryForObject("select count(*) from orders where status = ?", Integer.class, status);
    }

    public List<Map<String, Object>> customerByEmail(String email) {
        return jdbc.queryForList(CUSTOMER_SQL, email);
    }

    public List<Map<String, Object>> orderOwners() {
        return jdbc.queryForList("select o.id, c.email from orders o join customers c on c.id = o.customer_id");
    }

    public void addLine(Long orderId, Long productId) {
        jdbc.update("insert into order_line (order_id, product_id) values (?, ?)", orderId, productId);
    }

    public void closeOrder(Long orderId) {
        jdbc.update("update orders set status = 'CLOSED' where id = ?", orderId);
    }

    public void audit(String message) {
        jdbc.update("insert into audit_log (message) values (?)", message);
    }

    public List<Map<String, Object>> dump(String table) {
        String sql = "select * from " + table;
        return jdbc.queryForList(sql);
    }
}
