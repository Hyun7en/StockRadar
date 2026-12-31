package org.example.stockradar.feature.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 판매처 상품 하나의 상세 (#249).
 *
 * @param modelSlug 추적 모델이 아니면 null (modelName도 같다)
 * @param sellers   같은 카드를 파는 다른 판매처. 재고 있는 것부터 싼 순서 (#356)
 * @param others    같은 모델의 다른 카드. 카드마다 재고 있는 것부터 가장 싼 판매처 하나이고 최대 3개
 */
public record ProductDetailDto(ProductItemDto item,
                               @Schema(nullable = true) String modelSlug,
                               @Schema(nullable = true) String modelName,
                               List<ProductResponseDto> sellers,
                               List<ProductResponseDto> others) {
}
