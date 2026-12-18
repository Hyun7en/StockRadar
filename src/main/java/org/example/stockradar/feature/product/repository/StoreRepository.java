package org.example.stockradar.feature.product.repository;

import org.example.stockradar.feature.product.entity.Store;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StoreRepository extends JpaRepository<Store, Integer> {
    Optional<Store> findByName(String name);
}
