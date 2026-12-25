package org.example.stockradar.feature.product.dto;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 추적 모델의 최근 30일 시세 (#247).
 *
 * @param memoryGb          이 용량의 상품만 본 시세. null이면 모델 전체 (#288)
 * @param lowestPrice       기간 안의 최저가. 재고가 한 번도 없었으면 null
 * @param highestPrice      하루 최저가 중 가장 높은 값. 지금 최저가가 더 높으면 그 값
 * @param dailyLowestPrices 하루에 하나씩 30개(오늘이 마지막). 그날 재고가 있던 상품의 최저가이고, 종일 품절이거나 기록 전이면 null
 */
public record ModelPriceTrendDto(String slug,
                                 @Schema(nullable = true) Integer memoryGb,
                                 @Schema(nullable = true) Long lowestPrice,
                                 @Schema(nullable = true) Long highestPrice,
                                 @ArraySchema(schema = @Schema(nullable = true)) List<Long> dailyLowestPrices) {
}
