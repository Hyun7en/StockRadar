package org.example.stockradar.feature.crawl.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * 크롤러가 모델 하나의 목록을 끝까지 읽었을 때 Kafka(crawl-snapshots)로 보내는 상품 URL 목록 (ADR 0014).
 * 형식은 crawlingServer/messages.py와 같다. 필드를 바꾸면 양쪽을 같이 바꾼다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CrawlSnapshotMessage(String store, String model, List<String> productUrls) {

    /** 빈 목록은 모든 상품이 사라진 것이 아니라 수집이 잘못된 것으로 본다 */
    public boolean isValid() {
        return store != null && !store.isBlank()
                && model != null && !model.isBlank()
                && productUrls != null && !productUrls.isEmpty();
    }
}
