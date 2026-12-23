package org.example.stockradar.feature.product.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProductStoreRepository extends JpaRepository<ProductStore, Long> {

    /** 현재 재고가 마지막으로 알린 재고와 다른 상품 (아직 기준 상태가 없는 상품 포함) */
    @Query("SELECT ps.productStoreId FROM ProductStore ps " +
            "WHERE ps.lastNotifiedAvailability IS NULL OR ps.lastNotifiedAvailability <> ps.availability")
    List<Long> findIdsWithStockChange();

    /** 같은 상품을 동시에 처리해 알림이 두 번 가지 않도록 행을 잠근다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ps FROM ProductStore ps WHERE ps.productStoreId = :productStoreId")
    Optional<ProductStore> findByIdForUpdate(@Param("productStoreId") Long productStoreId);

    Optional<ProductStore> findByProductUrl(String productUrl);

    @Query("SELECT ps FROM ProductStore ps JOIN FETCH ps.product WHERE ps.productStoreId = :productStoreId")
    Optional<ProductStore> findWithProductById(@Param("productStoreId") Long productStoreId);

    @Query("SELECT ps FROM ProductStore ps JOIN FETCH ps.product WHERE ps.store.name = :storeName")
    List<ProductStore> findWithProductByStoreName(@Param("storeName") String storeName);

    /** 다른 값(재고·가격)을 덮어쓰지 않도록 횟수만 바꾼다 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE ProductStore ps SET ps.missingCount = ps.missingCount + 1 WHERE ps.productStoreId IN :ids")
    int increaseMissingCount(@Param("ids") List<Long> ids);

    // 상품명에 토큰(예: "5060")이 들어간 판매처 상품을 DTO로 조회. 정확한 모델 판별은 TrackedModel.matches로 한다
    @Query("SELECT new org.example.stockradar.feature.product.dto.ProductResponseDto(" +
            "ps.productStoreId, p.productId, p.productName, ps.availability, ps.currentPrice, ps.lastUpdated, ps.productUrl, s.name) " +
            "FROM ProductStore ps JOIN ps.product p JOIN ps.store s " +
            "WHERE LOWER(p.productName) LIKE LOWER(CONCAT('%', :token, '%'))")
    List<ProductResponseDto> findDtosByProductNameContaining(@Param("token") String token);

    @Query("SELECT new org.example.stockradar.feature.product.dto.ProductResponseDto(" +
            "ps.productStoreId, p.productId, p.productName, ps.availability, ps.currentPrice, ps.lastUpdated, ps.productUrl, s.name) " +
            "FROM ProductStore ps JOIN ps.product p JOIN ps.store s WHERE ps.productStoreId = :productStoreId")
    Optional<ProductResponseDto> findDtoById(@Param("productStoreId") Long productStoreId);

    /** 주소가 이 모양(LIKE)이 아닌 판매처 상품. 추적 모델은 TrackedModel.matches로 고른다 */
    @Query("SELECT new org.example.stockradar.feature.product.dto.ProductResponseDto(" +
            "ps.productStoreId, p.productId, p.productName, ps.availability, ps.currentPrice, ps.lastUpdated, ps.productUrl, s.name) " +
            "FROM ProductStore ps JOIN ps.product p JOIN ps.store s WHERE ps.productUrl NOT LIKE :productUrl")
    List<ProductResponseDto> findDtosByProductUrlNotLike(@Param("productUrl") String productUrl);
}
