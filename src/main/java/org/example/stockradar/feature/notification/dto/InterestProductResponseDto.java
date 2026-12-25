package org.example.stockradar.feature.notification.dto;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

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
    /** 판매처 이름 (#263) */
    private String storeName;
    private int availability;
    /** 오래 확인되지 않아 재고를 믿을 수 없으면 true (#142) */
    private boolean stale;
    /** 현재가. 품절이면 마지막으로 확인한 가격이고, 한 번도 확인하지 못했으면 null */
    @Schema(nullable = true)
    private Long currentPrice;
    /** 목표가. 정하지 않았으면 null (#162) */
    @Schema(nullable = true)
    private Long targetPrice;
    /** 최근 14일(오늘이 마지막)의 하루별 재고 비율 0~100. 기록 전인 날은 null. 상품 목록의 재고 띠와 같다 (#263) */
    @ArraySchema(schema = @Schema(nullable = true))
    private List<Integer> dailyStock;

}
