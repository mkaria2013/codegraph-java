package com.acme.shop.customer;

public interface CustomerService {
    Customer find(Long id);

    Customer register(String email);

    Customer touch(Long id);

    boolean exists(String email);
}
