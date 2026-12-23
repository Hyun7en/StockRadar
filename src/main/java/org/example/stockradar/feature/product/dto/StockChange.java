package org.example.stockradar.feature.product.dto;

import java.time.LocalDateTime;

/** 판매처 상품 하나의 재고가 바뀐 시점 (stock_history 한 줄) */
public record StockChange(Long productStoreId, Integer availability, LocalDateTime recordedAt) {

    public boolean inStock() {
        return availability > 0;
    }
}
