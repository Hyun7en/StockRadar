package org.example.stockradar.feature.product.repository;

import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProductStoreRepository extends JpaRepository<ProductStore, Long> {

    @Query("SELECT ps FROM ProductStore ps JOIN FETCH ps.product JOIN FETCH ps.store")
    List<ProductStore> findAllWithProduct();

    Optional<ProductStore> findByProductUrl(String productUrl);

    @Query("SELECT ps FROM ProductStore ps JOIN FETCH ps.product WHERE ps.productStoreId = :productStoreId")
    Optional<ProductStore> findWithProductById(@Param("productStoreId") Long productStoreId);

    // 상품명에 토큰(예: "5060")이 들어간 판매처 상품을 DTO로 조회. 정확한 모델 판별은 TrackedModel.matches로 한다
    @Query("SELECT new org.example.stockradar.feature.product.dto.ProductResponseDto(" +
            "ps.productStoreId, p.productId, p.productName, ps.availability, ps.currentPrice, ps.lastUpdated, ps.productUrl, s.name) " +
            "FROM ProductStore ps JOIN ps.product p JOIN ps.store s " +
            "WHERE LOWER(p.productName) LIKE LOWER(CONCAT('%', :token, '%'))")
    List<ProductResponseDto> findDtosByProductNameContaining(@Param("token") String token);
}
