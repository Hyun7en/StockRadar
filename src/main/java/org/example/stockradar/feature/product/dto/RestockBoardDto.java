package org.example.stockradar.feature.product.dto;

import java.util.List;

/**
 * 홈의 재고 현황 (#235).
 *
 * @param restocks  최근 14일에 품절이었다가 다시 들어온 상품, 최근 것부터
 * @param available 지금 살 수 있는 상품, 싼 것부터. restocks가 비었을 때만 채운다
 */
public record RestockBoardDto(List<RestockItemDto> restocks, List<RestockItemDto> available) {
}
