package com.acme.shop.web;

import com.acme.shop.order.OrderService;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HomeController {
    private final OrderService orderService;

    public HomeController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/")
    public String home() {
        return "home";
    }

    @GetMapping("/orders")
    public String orders() {
        orderService.recent();
        return "orders";
    }
}
