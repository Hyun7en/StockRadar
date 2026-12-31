package org.example.stockradar.feature.news.dto;

import jakarta.validation.constraints.NotNull;

/** 뉴스 화면 맨 위에 크게 보일지 (#359) */
public record NewsFeaturedDto(@NotNull(message = "크게 보일지 골라 주세요.") Boolean featured) {
}
