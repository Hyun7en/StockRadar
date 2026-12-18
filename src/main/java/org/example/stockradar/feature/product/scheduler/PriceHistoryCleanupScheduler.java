package org.example.stockradar.feature.product.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.product.repository.PriceHistoryRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 30일이 지난 가격 이력을 매일 새벽 3시에 삭제한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PriceHistoryCleanupScheduler {

    static final int RETENTION_DAYS = 30;

    private final PriceHistoryRepository priceHistoryRepository;

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void deleteExpiredPriceHistory() {
        LocalDateTime threshold = LocalDateTime.now().minusDays(RETENTION_DAYS);
        int deleted = priceHistoryRepository.deleteRecordedBefore(threshold);
        log.info("{}일 지난 가격 이력 {}건 삭제 (기준: {})", RETENTION_DAYS, deleted, threshold);
    }
}
