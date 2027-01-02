package org.example.stockradar.feature.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;

/**
 * @author Hyun7en
 */

@Builder
public record InterestProductRequestDto(
        @NotNull
        Long productStoreId,

        /** 목표가 (원). 정하지 않으면 null이고, 규칙은 TargetPriceRequestDto와 같다 (#249) */
        @Schema(nullable = true)
        @Min(value = 1, message = "목표가는 1원 이상으로 입력해 주세요.")
        @Max(value = 100_000_000, message = "목표가는 1억원 이하로 입력해 주세요.")
        Long targetPrice) {
}
