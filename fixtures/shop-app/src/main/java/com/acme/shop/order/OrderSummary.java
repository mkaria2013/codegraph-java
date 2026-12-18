package com.acme.shop.order;

import java.math.BigDecimal;

public record OrderSummary(Long id, String status, BigDecimal total) {
}
