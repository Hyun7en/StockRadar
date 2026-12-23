package org.example.stockradar.feature.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.example.stockradar.feature.product.TrackedModel;

/**
 * 추적 중인 모델 (화면의 모델 목록·탭)과 지금 재고.
 *
 * @param inStockCount 지금 재고가 있는 상품 수. 오래 확인되지 않은 상품은 세지 않는다 (#142)
 * @param lowestPrice  그 상품 중 최저가. 재고나 가격이 없으면 null
 */
public record ProductModelDto(String slug, String displayName, int inStockCount, @Schema(nullable = true) Long lowestPrice) {

    public static ProductModelDto of(TrackedModel model, int inStockCount, Long lowestPrice) {
        return new ProductModelDto(model.getSlug(), model.getDisplayName(), inStockCount, lowestPrice);
    }
}
