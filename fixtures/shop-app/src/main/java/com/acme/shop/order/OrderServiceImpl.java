package com.acme.shop.order;

import static com.acme.shop.util.Strings.join;

import com.acme.shop.customer.CustomerService;
import com.acme.shop.util.Fmt;
import com.acme.shop.util.Strings;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class OrderServiceImpl implements OrderService {
    private final OrderRepository orderRepository;
    private final CustomerService customerService;

    @Autowired
    private OrderNotifier notifier;

    public OrderServiceImpl(OrderRepository orderRepository, CustomerService customerService) {
        this.orderRepository = orderRepository;
        this.customerService = customerService;
    }

    @Override
    public Order find(Long id) {
        return orderRepository.findById(id).orElse(null);
    }

    @Override
    public Order find(String ref) {
        return find(Long.valueOf(ref));
    }

    @Override
    public Order create(Order order) {
        customerService.touch(order.getCustomer().getId());
        Order saved = orderRepository.save(order);
        notifier.notifyCreated(saved);
        return saved;
    }

    @Override
    public void remove(Long id) {
        orderRepository.deleteById(id);
    }

    @Override
    public List<Order> byEmail(String email) {
        return orderRepository.findByCustomerEmail(email);
    }

    @Override
    public List<Order> byEmailNative(String email) {
        return orderRepository.nativeByEmail(email);
    }

    @Override
    public List<Order> open() {
        return orderRepository.findOpen(OrderStatus.OPEN);
    }

    @Override
    public long countOpen() {
        return orderRepository.countByStatus(OrderStatus.OPEN);
    }

    @Override
    public void purge() {
        orderRepository.deleteByStatus(OrderStatus.CLOSED);
    }

    @Override
    public List<Order> recent() {
        List<Order> all = orderRepository.findAll();
        return all.isEmpty() ? Strings.blank(0) : all;
    }

    @Override
    public BigDecimal totalOf(Long id) {
        return orderRepository.calcTotal(id);
    }

    @Override
    public int close(Long id) {
        return orderRepository.updateStatus(id, OrderStatus.CLOSED);
    }

    @Override
    public String describe(Order order) {
        String a = Fmt.of(order);
        String b = Fmt.of(order.getCustomer());
        String c = Fmt.of(order.getLines().size());
        Runnable ping = new Runnable() {
            @Override
            public void run() {
                notifier.notifyCreated(order);
            }
        };
        ping.run();
        return join(" | ", a, b, c);
    }

    @Override
    public List<OrderSummary> summaries() {
        return orderRepository.findAll().stream().map(this::toSummary).collect(Collectors.toList());
    }

    @Override
    public void broadcast() {
        recent().forEach(o -> notifier.notifyCreated(o));
    }

    private OrderSummary toSummary(Order order) {
        Totals totals = new Totals();
        order.getLines().forEach(l -> totals.add(l.getPrice()));
        return new OrderSummary(order.getId(), order.getStatus().name(), totals.sum());
    }

    static class Totals {
        private BigDecimal sum = BigDecimal.ZERO;

        void add(BigDecimal amount) {
            sum = sum.add(amount);
        }

        BigDecimal sum() {
            return sum;
        }
    }
}
