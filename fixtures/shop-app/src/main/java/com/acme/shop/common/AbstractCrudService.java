package com.acme.shop.common;

import org.springframework.data.jpa.repository.JpaRepository;

public abstract class AbstractCrudService<T> {
    protected abstract JpaRepository<T, Long> repository();

    protected abstract String label();

    public T require(Long id) {
        return repository().findById(id).orElseThrow(() -> new IllegalStateException(label() + " " + id));
    }
}
