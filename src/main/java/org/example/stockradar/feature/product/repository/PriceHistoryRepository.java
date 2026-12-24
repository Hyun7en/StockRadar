package org.example.stockradar.feature.product.repository;

import org.example.stockradar.feature.product.dto.PriceChange;
import org.example.stockradar.feature.product.entity.PriceHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface PriceHistoryRepository extends JpaRepository<PriceHistory, Long> {

    List<PriceHistory> findByProductStore_ProductStoreIdOrderByRecordedAtAsc(Long productStoreId);

    /** 상품마다 from 직전의 기록 하나 (StockHistoryRepository#findLastBefore와 같은 방법) */
    @Query("SELECT new org.example.stockradar.feature.product.dto.PriceChange(ph.productStore.productStoreId, ph.price, ph.recordedAt) " +
            "FROM (SELECT h.productStore.productStoreId AS productStoreId, MAX(h.recordedAt) AS lastAt FROM PriceHistory h " +
            "WHERE h.productStore.productStoreId IN :ids AND h.recordedAt < :from GROUP BY h.productStore.productStoreId) l " +
            "JOIN PriceHistory ph ON ph.productStore.productStoreId = l.productStoreId AND ph.recordedAt = l.lastAt " +
            "ORDER BY ph.priceHistoryId")
    List<PriceChange> findLastBefore(@Param("ids") Collection<Long> ids, @Param("from") LocalDateTime from);

    /** from부터의 기록, 상품마다 오래된 순 */
    @Query("SELECT new org.example.stockradar.feature.product.dto.PriceChange(ph.productStore.productStoreId, ph.price, ph.recordedAt) " +
            "FROM PriceHistory ph WHERE ph.productStore.productStoreId IN :ids AND ph.recordedAt >= :from " +
            "ORDER BY ph.productStore.productStoreId, ph.recordedAt, ph.priceHistoryId")
    List<PriceChange> findSince(@Param("ids") Collection<Long> ids, @Param("from") LocalDateTime from);

    @Modifying
    @Query("DELETE FROM PriceHistory ph WHERE ph.recordedAt < :threshold")
    int deleteRecordedBefore(@Param("threshold") LocalDateTime threshold);
}
