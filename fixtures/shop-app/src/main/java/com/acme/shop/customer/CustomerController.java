package com.acme.shop.customer;

import org.springframework.web.bind.annotation.RestController;

@RestController
public class CustomerController implements CustomerApi {
    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @Override
    public Customer get(Long id) {
        return customerService.find(id);
    }

    @Override
    public Customer register(String email) {
        return customerService.register(email);
    }
}
