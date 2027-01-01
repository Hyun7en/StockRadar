package org.example.stockradar.feature.product.dto;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 목록에 보여 주는 제품 하나와 최근 재고·가격의 요약 (#235, #249).
 *
 * @param restockedAt    최근 14일 안에 다시 들어온 시각. 그런 적이 없으면 null
 * @param dailyStock     최근 14일(오늘이 마지막)의 하루별 재고 비율 0~100. 기록 전인 날은 null
 * @param lowestIn90Days 지금 살 수 있고 최근 90일 중 가장 싼지 (PriceTimelineService)
 * @param priceMonthAgo  지금 살 수 있는 제품의 30일 전 가격. 품절이거나 그때 기록이 없으면 null (#354)
 */
public record ProductItemDto(ProductResponseDto product,
                             @Schema(nullable = true) LocalDateTime restockedAt,
                             @ArraySchema(schema = @Schema(nullable = true)) List<Integer> dailyStock,
                             boolean lowestIn90Days,
                             @Schema(nullable = true) Long priceMonthAgo) {
}
