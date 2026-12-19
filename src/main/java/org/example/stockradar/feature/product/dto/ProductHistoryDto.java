package org.example.stockradar.feature.product.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 판매처 상품 하나의 기간별 가격·재고 변화 (그래프용, #135).
 * 값은 바뀐 시점만 들어 있고 다음 시점까지 그대로 이어진다. 기간 전부터 이어진 값은 from 시각으로 넣는다.
 */
public record ProductHistoryDto(LocalDateTime from, LocalDateTime to, List<PricePoint> prices, List<StockPoint> stocks) {

    public record PricePoint(LocalDateTime at, Long price) {
    }

    public record StockPoint(LocalDateTime at, boolean inStock) {
    }
}
