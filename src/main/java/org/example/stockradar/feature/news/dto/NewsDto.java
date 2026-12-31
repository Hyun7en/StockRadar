package org.example.stockradar.feature.news.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.example.stockradar.feature.news.entity.News;
import org.example.stockradar.feature.news.entity.NewsCategory;
import org.example.stockradar.feature.product.TrackedModel;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 뉴스 하나 (#271). publishedOn은 기사가 나온 날짜, createdAt은 올린 때다 */
public record NewsDto(Long newsId, String url, String title, String source, NewsCategory category, String summary,
                      /* 관련 모델의 slug */
                      @Schema(nullable = true) String model,
                      /* 화면에 보이는 모델 이름. 모델이 없거나 추적 모델에서 빠졌으면 null */
                      @Schema(nullable = true) String modelName,
                      LocalDate publishedOn, List<String> points, boolean featured, LocalDateTime createdAt) {

    public static NewsDto of(News news) {
        String modelName = TrackedModel.fromSlug(news.getModel()).map(TrackedModel::getDisplayName).orElse(null);
        return new NewsDto(news.getNewsId(), news.getUrl(), news.getTitle(), news.getSource(), news.getCategory(), news.getSummary(),
                news.getModel(), modelName, news.getPublishedOn(), news.getPointLines(), news.isFeatured(), news.getCreatedAt());
    }
}
