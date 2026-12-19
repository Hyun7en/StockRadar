package org.example.stockradar.feature.product.repository;

import org.example.stockradar.feature.product.entity.StockHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface StockHistoryRepository extends JpaRepository<StockHistory, Long> {

    List<StockHistory> findByProductStore_ProductStoreIdOrderByRecordedAtAsc(Long productStoreId);

    @Modifying
    @Query("DELETE FROM StockHistory sh WHERE sh.recordedAt < :threshold")
    int deleteRecordedBefore(@Param("threshold") LocalDateTime threshold);
}
