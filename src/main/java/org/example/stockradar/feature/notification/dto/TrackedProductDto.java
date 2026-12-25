package org.example.stockradar.feature.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 내가 알림을 받는 상품 하나 (#247). 상품 목록의 알림 받기 버튼이 지금 상태를 보여 줄 때 쓴다.
 *
 * @param targetPrice 목표가. 정하지 않았으면 null
 */
public record TrackedProductDto(Long productStoreId, @Schema(nullable = true) Long targetPrice) {
}
