package com.acme.shop.customer;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CustomerServiceImpl implements CustomerService {
    private final CustomerRepository customerRepository;

    @Override
    public Customer find(Long id) {
        return customerRepository.findById(id).orElseThrow();
    }

    @Override
    public Customer register(String email) {
        Customer c = new Customer();
        c.setEmail(email);
        return customerRepository.save(c);
    }

    @Override
    public Customer touch(Long id) {
        Customer c = find(id);
        c.setLastSeen(Instant.now());
        return customerRepository.save(c);
    }

    @Override
    public boolean exists(String email) {
        return customerRepository.findByEmail(email).isPresent();
    }
}
