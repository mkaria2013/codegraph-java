package com.acme.shop.order;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.acme.shop.customer.CustomerService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class OrderServiceTest {
    private final OrderRepository repo = Mockito.mock(OrderRepository.class);
    private final CustomerService customers = Mockito.mock(CustomerService.class);
    private OrderService service;

    @BeforeEach
    void setUp() {
        service = new OrderServiceImpl(repo, customers);
    }

    @Test
    void findsOrder() {
        Mockito.when(repo.findById(1L)).thenReturn(Optional.of(new Order()));
        assertNotNull(service.find(1L));
    }

    @Test
    void listsByEmail() {
        Mockito.when(repo.findByCustomerEmail("a@b.c")).thenReturn(List.of());
        assertTrue(service.byEmail("a@b.c").isEmpty());
    }
}
