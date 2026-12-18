package com.acme.shop.order;

import com.acme.shop.common.ApiPaths;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/{id}")
    public OrderDto get(@PathVariable Long id) {
        return OrderDto.of(orderService.find(id));
    }

    @GetMapping("/by-ref/{ref}")
    public OrderDto getByRef(@PathVariable String ref) {
        return OrderDto.of(orderService.find(ref));
    }

    @GetMapping(ApiPaths.RECENT)
    public List<OrderDto> recent() {
        return orderService.recent().stream().map(OrderDto::of).collect(Collectors.toList());
    }

    @GetMapping("/search")
    public List<Order> search(@RequestParam String email) {
        return orderService.byEmail(email);
    }

    @GetMapping("/{id}/total")
    public BigDecimal total(@PathVariable Long id) {
        return orderService.totalOf(id);
    }

    @PostMapping
    public ResponseEntity<OrderDto> create(@RequestBody Order order) {
        return ResponseEntity.ok(OrderDto.of(orderService.create(order)));
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        orderService.remove(id);
    }
}
