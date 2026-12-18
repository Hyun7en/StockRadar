package org.example.stockradar.feature.product.repository;

import org.example.stockradar.feature.product.entity.PriceHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface PriceHistoryRepository extends JpaRepository<PriceHistory, Long> {

    List<PriceHistory> findByProductStore_ProductStoreIdOrderByRecordedAtAsc(Long productStoreId);

    @Modifying
    @Query("DELETE FROM PriceHistory ph WHERE ph.recordedAt < :threshold")
    int deleteRecordedBefore(@Param("threshold") LocalDateTime threshold);
}
