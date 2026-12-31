package org.example.stockradar.feature.news.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.example.stockradar.feature.news.dto.NewsRequestDto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 관리자가 올린 기사 링크와 소개 (#271, ADR 0028) */
@Entity
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class News {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long newsId;

    @Column(nullable = false, length = 500)
    private String url;

    @Column(nullable = false, length = 100)
    private String title;

    /** 매체 이름 */
    @Column(nullable = false, length = 50)
    private String source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NewsCategory category;

    @Column(nullable = false, length = 200)
    private String summary;

    /** 관련 모델 (TrackedModel의 slug). 없으면 null */
    @Column(length = 20)
    private String model;

    /** 기사가 나온 날짜 */
    @Column(nullable = false)
    private LocalDate publishedOn;

    /** "이 기사에서 볼 수 있는 것". 줄바꿈으로 나눈다. 없으면 null */
    @Column(length = 200)
    private String points;

    /** 뉴스 화면 맨 위에 크게 보이는지. 많아야 하나다 */
    @Setter
    @Column(nullable = false)
    private boolean featured;

    /** 올린 때 */
    @Column(nullable = false)
    private LocalDateTime createdAt;

    public List<String> getPointLines() {
        return points == null ? List.of() : List.of(points.split("\n"));
    }

    /** 새 뉴스와 고친 뉴스에 같은 값을 넣는다. 올린 때는 바꾸지 않는다 (#359) */
    public void write(NewsRequestDto request, String modelSlug) {
        this.url = request.url();
        this.title = request.title();
        this.source = request.source();
        this.category = request.category();
        this.summary = request.summary();
        this.model = modelSlug;
        this.publishedOn = request.publishedOn();
        this.points = request.points().isEmpty() ? null : String.join("\n", request.points());
        this.featured = request.featured();
    }
}
