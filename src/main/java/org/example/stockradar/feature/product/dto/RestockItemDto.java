package org.example.stockradar.feature.product.dto;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 홈에 보여 주는 상품 하나 (#235).
 *
 * @param restockedAt 다시 들어온 시각. 재입고가 아니라 지금 살 수 있어서 보여 주는 상품은 null
 * @param dailyStock  최근 14일(오늘이 마지막)의 하루별 재고 비율 0~100. 기록 전인 날은 null
 */
public record RestockItemDto(ProductResponseDto product,
                             @Schema(nullable = true) LocalDateTime restockedAt,
                             @ArraySchema(schema = @Schema(nullable = true)) List<Integer> dailyStock) {
}
