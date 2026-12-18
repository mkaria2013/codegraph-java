package com.acme.shop.customer;

import com.acme.shop.common.BaseEntity;
import com.acme.shop.order.Order;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "customers")
@Getter
@Setter
public class Customer extends BaseEntity {
    private String email;

    private Instant lastSeen;

    @OneToMany(mappedBy = "customer")
    private List<Order> orders = new ArrayList<>();
}
