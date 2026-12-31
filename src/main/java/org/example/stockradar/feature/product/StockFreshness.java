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

    /** 수집 주기(기본 10분). 이보다 오래된 결과는 뒤에 더 새 결과가 있거나 곧 다시 수집되므로 그때 알린다 (ADR 0018) */
    private static final Duration NOTIFY_LIMIT = Duration.ofMinutes(10);

    private StockFreshness() {
    }

    public static boolean isStale(LocalDateTime lastUpdated) {
        return lastUpdated == null || lastUpdated.isBefore(freshSince());
    }

    /** 이 시각부터 확인한 재고만 믿는다 */
    public static LocalDateTime freshSince() {
        return LocalDateTime.now().minus(LIMIT);
    }

    /** 알림을 보낼 만큼 최근에 확인한 재고·가격인지 */
    public static boolean isRecentEnoughToNotify(LocalDateTime lastUpdated) {
        return !lastUpdated.isBefore(notifiableSince());
    }

    /** 이 시각부터 확인한 재고·가격만 알린다 */
    public static LocalDateTime notifiableSince() {
        return LocalDateTime.now().minus(NOTIFY_LIMIT);
    }
}
