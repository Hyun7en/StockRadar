package org.example.stockradar.feature.news.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.example.stockradar.global.response.PageResponse;

/** 뉴스 화면 (#271) */
public record NewsListDto(
        /* 크게 보이는 뉴스. 분류나 쪽과 관계없이 같고, 없거나 모델로 찾았으면 null */
        @Schema(nullable = true) NewsDto featured,
        /* 크게 보이는 뉴스를 뺀 목록. 모델로 찾았으면 크게 보이는 뉴스도 들어 있다 */
        PageResponse<NewsDto> news) {
}
