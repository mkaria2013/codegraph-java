package com.acme.shop.dao;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;

@Repository
public class StockDao {
    private final JdbcTemplate jdbc;

    public StockDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void purge(int days) {
        new SimpleJdbcCall(jdbc).withProcedureName("purge_stock").execute(days);
    }

    public void recalc(Long productId) {
        jdbc.update("{call recalc_stock(?)}", productId);
    }
}
