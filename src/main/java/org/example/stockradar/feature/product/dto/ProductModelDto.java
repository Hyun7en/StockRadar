package org.example.stockradar.feature.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.example.stockradar.feature.product.TrackedModel;

/**
 * 추적 중인 모델 (화면의 모델 목록·탭)과 지금 재고.
 * productCount는 수집된 모든 제품 수. 0이면 품절이 아니라 제품이 없는 모델이다 (#433).
 * inStockCount는 지금 재고가 있는 제품 수. 오래 확인되지 않은 제품은 세지 않는다 (#142).
 * lowestPrice는 그 제품 중 최저가. 재고나 가격이 없으면 null
 */
public record ProductModelDto(String slug, String displayName, int productCount, int inStockCount,
                              @Schema(nullable = true) Long lowestPrice) {

    public static ProductModelDto of(TrackedModel model, int productCount, int inStockCount, Long lowestPrice) {
        return new ProductModelDto(model.getSlug(), model.getDisplayName(), productCount, inStockCount, lowestPrice);
    }
}
