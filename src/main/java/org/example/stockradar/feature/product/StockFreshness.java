package org.example.stockradar.feature.product;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 재고 정보가 아직 믿을 만한지 판단한다 (#142).
 * 판매처 목록에서 사라졌거나 크롤러가 멈춘 상품은 갱신되지 않아 마지막 재고가 그대로 남는다.
 */
public final class StockFreshness {

    /** 수집 주기(기본 10분)의 12배. 몇 번 실패해도 바로 바뀌지 않게 여유를 둔다 */
    private static final Duration LIMIT = Duration.ofHours(2);

    private StockFreshness() {
    }

    public static boolean isStale(LocalDateTime lastUpdated) {
        return lastUpdated == null || lastUpdated.isBefore(LocalDateTime.now().minus(LIMIT));
    }
}
