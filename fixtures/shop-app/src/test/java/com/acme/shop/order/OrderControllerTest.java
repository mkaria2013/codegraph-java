package com.acme.shop.order;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class OrderControllerTest {
    @Test
    void getsOrder() {
        OrderService service = Mockito.mock(OrderService.class);
        OrderController controller = new OrderController(service);
        Mockito.when(service.find(1L)).thenReturn(new Order());
        assertEquals(1L, controller.get(1L).getId());
    }
}
