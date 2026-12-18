package com.acme.shop.common;

import jakarta.persistence.Embeddable;

@Embeddable
public class Address {
    private String street;
    private String city;

    public String getCity() {
        return city;
    }
}
