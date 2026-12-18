package com.acme.shop.catalog;

import com.acme.shop.common.AbstractCrudService;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;

@Service
public class ProductService extends AbstractCrudService<Product> {
    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    protected JpaRepository<Product, Long> repository() {
        return productRepository;
    }

    @Override
    protected String label() {
        return "product";
    }

    @Override
    public Product require(Long id) {
        return super.require(id);
    }

    public Product bySku(String sku) {
        return productRepository.findBySku(sku).orElseThrow();
    }
}
