package org.example.stockradar.feature.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** 목표가 (원). null이면 목표가 알림을 끈다 */
public record TargetPriceRequestDto(
        @Schema(nullable = true)
        @Min(value = 1, message = "목표가는 1원 이상으로 입력해 주세요.")
        @Max(value = 100_000_000, message = "목표가는 1억원 이하로 입력해 주세요.")
        Long targetPrice
) {
}
