package org.example.stockradar.feature.news.dto;

import org.example.stockradar.feature.news.entity.News;
import org.example.stockradar.feature.news.entity.NewsCategory;

import java.time.LocalDateTime;

/** 뉴스 하나 (#271). createdAt은 기사가 나온 때가 아니라 올린 때다 */
public record NewsDto(Long newsId, String url, String title, String source, NewsCategory category, String summary,
                      boolean featured, LocalDateTime createdAt) {

    public static NewsDto of(News news) {
        return new NewsDto(news.getNewsId(), news.getUrl(), news.getTitle(), news.getSource(), news.getCategory(),
                news.getSummary(), news.isFeatured(), news.getCreatedAt());
    }
}
