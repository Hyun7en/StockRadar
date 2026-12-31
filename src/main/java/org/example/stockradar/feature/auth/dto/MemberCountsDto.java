package org.example.stockradar.feature.auth.dto;

/** 헤더의 닉네임 메뉴에 보이는 숫자 (#322). inStock: 알림 받는 상품 중 지금 재고가 있는 것 */
public record MemberCountsDto(long tracked, long inStock, long boards, long comments) {
}
