package org.example.stockradar.feature.product.repository;

import org.example.stockradar.feature.product.dto.StockChange;
import org.example.stockradar.feature.product.entity.StockHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface StockHistoryRepository extends JpaRepository<StockHistory, Long> {

    List<StockHistory> findByProductStore_ProductStoreIdOrderByRecordedAtAsc(Long productStoreId);

    /**
     * 상품마다 from 직전의 기록 하나. 묶음마다 인덱스 (product_store_id, recorded_at)의 끝만 읽는다.
     * 상품마다 ORDER BY ... LIMIT 1로 찾으면 그 상품의 이력을 전부 읽는다 (#235에서 EXPLAIN으로 확인).
     */
    @Query("SELECT new org.example.stockradar.feature.product.dto.StockChange(sh.productStore.productStoreId, sh.availability, sh.recordedAt) " +
            "FROM (SELECT h.productStore.productStoreId AS productStoreId, MAX(h.recordedAt) AS lastAt FROM StockHistory h " +
            "WHERE h.productStore.productStoreId IN :ids AND h.recordedAt < :from GROUP BY h.productStore.productStoreId) l " +
            "JOIN StockHistory sh ON sh.productStore.productStoreId = l.productStoreId AND sh.recordedAt = l.lastAt " +
            "ORDER BY sh.stockHistoryId")
    List<StockChange> findLastBefore(@Param("ids") Collection<Long> ids, @Param("from") LocalDateTime from);

    /** from부터의 기록, 상품마다 오래된 순 */
    @Query("SELECT new org.example.stockradar.feature.product.dto.StockChange(sh.productStore.productStoreId, sh.availability, sh.recordedAt) " +
            "FROM StockHistory sh WHERE sh.productStore.productStoreId IN :ids AND sh.recordedAt >= :from " +
            "ORDER BY sh.productStore.productStoreId, sh.recordedAt, sh.stockHistoryId")
    List<StockChange> findSince(@Param("ids") Collection<Long> ids, @Param("from") LocalDateTime from);

    @Modifying
    @Query("DELETE FROM StockHistory sh WHERE sh.recordedAt < :threshold")
    int deleteRecordedBefore(@Param("threshold") LocalDateTime threshold);
}
