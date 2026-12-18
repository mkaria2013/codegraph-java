package com.acme.shop.jobs;

import com.acme.shop.order.OrderService;
import com.acme.shop.order.OrderSummary;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class OrderEventListener {
    private final OrderService orderService;

    public OrderEventListener(OrderService orderService) {
        this.orderService = orderService;
    }

    @KafkaListener(topics = "orders")
    public void onMessage(String payload) {
        orderService.find(Long.valueOf(payload));
    }

    @EventListener
    public void onSummary(OrderSummary summary) {
        orderService.countOpen();
    }
}
