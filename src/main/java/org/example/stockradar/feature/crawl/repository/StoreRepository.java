package org.example.stockradar.feature.crawl.repository;

import org.example.stockradar.feature.crawl.entity.Store;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StoreRepository extends JpaRepository<Store, Integer> {
    Optional<Store> findByName(String name);
}
