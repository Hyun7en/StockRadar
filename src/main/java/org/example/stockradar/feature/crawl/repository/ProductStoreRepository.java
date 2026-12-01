package org.example.stockradar.feature.crawl.repository;

import org.example.stockradar.feature.crawl.entity.ProductStore;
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

    // 상품명 키워드(표기 변형 5가지)로 판매처별 상품 조회
    @Query("SELECT ps FROM ProductStore ps JOIN FETCH ps.product p " +
            "WHERE LOWER(p.productName) LIKE %:keyword1% OR " +
            "LOWER(p.productName) LIKE %:keyword2% OR " +
            "LOWER(p.productName) LIKE %:keyword3% OR " +
            "LOWER(p.productName) LIKE %:keyword4% OR " +
            "LOWER(p.productName) LIKE %:keyword5%")
    List<ProductStore> findByProductNameKeywords(
            @Param("keyword1") String keyword1,
            @Param("keyword2") String keyword2,
            @Param("keyword3") String keyword3,
            @Param("keyword4") String keyword4,
            @Param("keyword5") String keyword5);

    @Query("SELECT new org.example.stockradar.feature.product.dto.ProductResponseDto(" +
            "ps.productStoreId, p.productId, p.productName, ps.availability, ps.currentPrice, ps.lastUpdated, ps.productUrl) " +
            "FROM ProductStore ps JOIN ps.product p " +
            "WHERE LOWER(p.productName) LIKE %:keyword1% OR " +
            "LOWER(p.productName) LIKE %:keyword2% OR " +
            "LOWER(p.productName) LIKE %:keyword3% OR " +
            "LOWER(p.productName) LIKE %:keyword4% OR " +
            "LOWER(p.productName) LIKE %:keyword5%")
    List<ProductResponseDto> findDtosByProductNameKeywords(
            @Param("keyword1") String keyword1,
            @Param("keyword2") String keyword2,
            @Param("keyword3") String keyword3,
            @Param("keyword4") String keyword4,
            @Param("keyword5") String keyword5);
}
