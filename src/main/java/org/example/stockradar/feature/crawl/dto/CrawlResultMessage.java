package org.example.stockradar.feature.crawl.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

/**
 * 크롤러가 Kafka(crawl-results)로 보내는 수집 결과 한 건.
 * 형식은 crawlingServer/messages.py와 같다. 필드를 바꾸면 양쪽을 같이 바꾼다.
 *
 * @param price     품절이면 null (판매처가 가격을 보여 주지 않음)
 * @param crawledAt 판매처에서 읽은 시각. 늦게 처리해도 이력과 갱신 시각은 이 시각으로 남긴다 (#177)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CrawlResultMessage(
        String store,
        String category,
        String productName,
        String productUrl,
        boolean inStock,
        Long price,
        Instant crawledAt
) {
    public boolean isValid() {
        return store != null && !store.isBlank()
                && category != null && !category.isBlank()
                && productName != null && !productName.isBlank()
                && productUrl != null && !productUrl.isBlank()
                && crawledAt != null;
    }
}
