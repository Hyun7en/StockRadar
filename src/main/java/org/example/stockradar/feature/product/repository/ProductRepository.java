package org.example.stockradar.feature.product.repository;

import org.example.stockradar.feature.product.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {
    Optional<Product> findByModelName(String modelName);
}
