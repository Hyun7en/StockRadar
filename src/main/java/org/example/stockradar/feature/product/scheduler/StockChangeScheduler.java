package org.example.stockradar.feature.product.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.service.StockChangeService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/** 수집 직후 재고 변화를 확인하지 못한 상품(그사이 앱이 꺼졌거나 DB 오류)을 1분마다 다시 확인한다 (ADR 0015). 감지는 StockChangeService */
@Component
@Slf4j
@RequiredArgsConstructor
public class StockChangeScheduler {

    private final ProductStoreRepository productStoreRepository;
    private final StockChangeService stockChangeService;

    // 이전 실행이 아직 끝나지 않았으면 이번 회차는 건너뜀
    private final AtomicBoolean isRunning = new AtomicBoolean(false);

    @Scheduled(cron = "0 */1 * * * *")
    public void checkStockChanges() {
        if (!isRunning.compareAndSet(false, true)) {
            return;
        }
        try {
            for (Long productStoreId : productStoreRepository.findIdsWithStockChange()) {
                try {
                    stockChangeService.checkAndNotify(productStoreId);
                } catch (Exception e) {
                    log.error("판매처 상품 ID {} 재고 변화 확인 중 오류", productStoreId, e);
                }
            }
        } finally {
            isRunning.set(false);
        }
    }
}
