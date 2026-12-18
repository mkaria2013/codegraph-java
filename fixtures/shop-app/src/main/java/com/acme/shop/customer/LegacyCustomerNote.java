package com.acme.shop.customer;

import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;

@Entity
@Table(name = "customer_notes")
public class LegacyCustomerNote {
    @Id
    private Long id;

    private String text;

    public String getText() {
        return text;
    }
}
