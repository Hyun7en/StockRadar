package org.example.stockradar.feature.product.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProductResponseDto {
    /** 판매처별 상품 ID (관심상품 등록 단위) */
    private Long productStoreId;
    private String productName;
    private Integer availability;
    private Long price;
    private LocalDateTime lastUpdated;
    private Long productId;
    private String productUrl;
    /** 판매처 이름 (출처 표시용, ADR 0006) */
    private String storeName;

    // 쿼리에서 필요한 생성자 추가
    public ProductResponseDto(Long productStoreId, Long productId, String productName,
                              Integer availability, Long price,
                              LocalDateTime lastUpdated, String productUrl, String storeName) {
        this.productStoreId = productStoreId;
        this.productId = productId;
        this.productName = productName;
        this.availability = availability;
        this.price = price;
        this.lastUpdated = lastUpdated;
        this.productUrl = productUrl;
        this.storeName = storeName;
    }

}
