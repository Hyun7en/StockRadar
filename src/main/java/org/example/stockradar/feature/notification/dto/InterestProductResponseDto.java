package org.example.stockradar.feature.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * @author Hyun7en
 */

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InterestProductResponseDto {
    private Long productStoreId;
    private String productName;
    @Schema(nullable = true)
    private String category;
    private String productUrl;
    private int availability;
    /** 오래 확인되지 않아 재고를 믿을 수 없으면 true (#142) */
    private boolean stale;

}
