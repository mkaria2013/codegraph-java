package com.acme.shop.order;

import java.math.BigDecimal;
import java.util.List;

public interface OrderService {
    /** Finds one order by id. Returns null when it is absent. */
    Order find(Long id);

    Order find(String ref);

    Order create(Order order);

    void remove(Long id);

    List<Order> byEmail(String email);

    List<Order> byEmailNative(String email);

    List<Order> open();

    long countOpen();

    void purge();

    List<Order> recent();

    BigDecimal totalOf(Long id);

    int close(Long id);

    String describe(Order order);

    List<OrderSummary> summaries();

    void broadcast();
}
