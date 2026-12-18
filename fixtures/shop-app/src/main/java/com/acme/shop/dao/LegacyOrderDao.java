package com.acme.shop.dao;

import com.acme.shop.catalog.Product;
import com.acme.shop.customer.Customer;
import com.acme.shop.customer.LegacyCustomerNote;
import com.acme.shop.order.Order;
import java.util.List;
import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

@Repository
public class LegacyOrderDao {
    @PersistenceContext
    private EntityManager em;

    public void save(Order order) {
        em.persist(order);
    }

    public Order load(Long id) {
        return em.find(Order.class, id);
    }

    @SuppressWarnings("unchecked")
    public List<Customer> customers() {
        return em.createQuery("select c from Customer c").getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<Product> activeProducts() {
        return em.createNativeQuery("select * from products where active = 1", Product.class).getResultList();
    }

    public void addNote(LegacyCustomerNote note) {
        em.persist(note);
    }
}
