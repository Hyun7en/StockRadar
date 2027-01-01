package org.example.stockradar.feature.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import org.example.stockradar.feature.product.StockFreshness;
import org.example.stockradar.feature.product.TrackedModel;

import java.time.LocalDateTime;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProductResponseDto {
    /** 판매처별 제품 ID (관심 제품 등록 단위) */
    private Long productStoreId;
    @Schema(nullable = true)
    private String productName;
    @Schema(nullable = true)
    private Integer availability;
    /** 품절이면 null일 수 있다 */
    @Schema(nullable = true)
    private Long price;
    @Schema(nullable = true)
    private LocalDateTime lastUpdated;
    /** 오래 확인되지 않아 재고를 믿을 수 없으면 true (#142) */
    private boolean stale;
    private Long productId;
    private String productUrl;
    /** 판매처 이름 (출처 표시용, ADR 0006) */
    @Schema(nullable = true)
    private String storeName;
    /** 메모리 용량(GB). 추적 모델이 아니거나 제품 이름으로 알 수 없으면 null (#251) */
    @Schema(nullable = true)
    private Integer memoryGb;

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
        this.stale = StockFreshness.isStale(lastUpdated);
        this.productUrl = productUrl;
        this.storeName = storeName;
        this.memoryGb = TrackedModel.fromProductName(productName).map(model -> model.memoryOf(productName)).orElse(null);
    }

}
