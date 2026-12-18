package com.acme.shop.order;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, Long> {
    List<Order> findByCustomerEmail(String email);

    long countByStatus(OrderStatus status);

    void deleteByStatus(OrderStatus status);

    @Query("select o from Order o where o.status = :status")
    List<Order> findOpen(@Param("status") OrderStatus status);

    @Modifying
    @Query("update Order o set o.status = :status where o.id = :id")
    int updateStatus(@Param("id") Long id, @Param("status") OrderStatus status);

    @Query(value = "select o.* from orders o join customers c on c.id = o.customer_id where c.email = ?1", nativeQuery = true)
    List<Order> nativeByEmail(String email);

    @Procedure("calc_order_total")
    BigDecimal calcTotal(Long id);
}
