package com.acme.shop.order;

import java.math.BigDecimal;
import lombok.Data;

@Data
public class OrderDto {
    private Long id;
    private String status;
    private BigDecimal total;

    public static OrderDto of(Order order) {
        OrderDto dto = new OrderDto();
        dto.setId(order.getId());
        dto.setStatus(order.getStatus().name());
        return dto;
    }
}
