package org.example.stockradar.feature.product.dto;

import java.util.List;

/**
 * 홈의 재고 현황 (#235).
 *
 * @param restocks  최근 14일에 품절이었다가 다시 들어온 상품, 최근 것부터
 * @param available 지금 살 수 있는 상품. 모델마다 가장 싼 것 하나씩, 최근에 다시 들어온 것부터 (#247)
 */
public record RestockBoardDto(List<ProductItemDto> restocks, List<ProductItemDto> available) {
}
