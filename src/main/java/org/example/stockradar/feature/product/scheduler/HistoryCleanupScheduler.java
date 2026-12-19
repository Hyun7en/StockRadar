package org.example.stockradar.feature.product.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.product.repository.PriceHistoryRepository;
import org.example.stockradar.feature.product.repository.StockHistoryRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 1년이 지난 가격·재고 이력을 매일 새벽 3시에 삭제한다 (ADR 0013).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HistoryCleanupScheduler {

    static final int RETENTION_DAYS = 365;

    private final PriceHistoryRepository priceHistoryRepository;
    private final StockHistoryRepository stockHistoryRepository;

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void deleteExpiredHistory() {
        LocalDateTime threshold = LocalDateTime.now().minusDays(RETENTION_DAYS);
        int prices = priceHistoryRepository.deleteRecordedBefore(threshold);
        int stocks = stockHistoryRepository.deleteRecordedBefore(threshold);
        log.info("{}일 지난 이력 삭제: 가격 {}건, 재고 {}건 (기준: {})", RETENTION_DAYS, prices, stocks, threshold);
    }
}
