package com.acme.shop.customer;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class CustomerServiceTest {
    @Test
    void registersCustomer() {
        CustomerRepository repo = Mockito.mock(CustomerRepository.class);
        CustomerService service = new CustomerServiceImpl(repo);
        assertNotNull(service.register("a@b.c"));
    }
}
