package org.example.stockradar.feature.crawl.repository;

import org.example.stockradar.feature.crawl.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {
    Optional<Product> findByModelName(String modelName);
}
