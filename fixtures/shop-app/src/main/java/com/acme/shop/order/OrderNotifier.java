package com.acme.shop.order;

import com.acme.shop.util.Fmt;
import org.springframework.stereotype.Component;

@Component
public class OrderNotifier {
    public void notifyCreated(Order order) {
        if (order.getStatus().isTerminal()) {
            return;
        }
        System.out.println(Fmt.of(order));
    }
}
