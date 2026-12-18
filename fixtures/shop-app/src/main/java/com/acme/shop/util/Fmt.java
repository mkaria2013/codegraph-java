package com.acme.shop.util;

import com.acme.shop.customer.Customer;
import com.acme.shop.order.Order;

public final class Fmt {
    private Fmt() {
    }

    public static String of(Order order) {
        return "order " + order.getId();
    }

    public static String of(Customer customer) {
        return "customer " + customer.getEmail();
    }

    public static String of(int amount) {
        return "#" + amount;
    }
}
