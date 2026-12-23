package org.example.stockradar.feature.product.dto;

import java.time.LocalDateTime;

/** 판매처 상품 하나의 가격이 바뀐 시점 (price_history 한 줄) */
public record PriceChange(Long productStoreId, Long price, LocalDateTime recordedAt) {
}
