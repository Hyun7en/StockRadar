package org.example.stockradar.feature.product.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.service.StockChangeService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/** 1분마다 모든 판매처 상품의 재고 변화를 확인한다. 감지·알림은 StockChangeService */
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
            // product·store를 fetch join으로 읽는다 (스케줄러 스레드에서 지연 로딩 금지)
            for (ProductStore productStore : productStoreRepository.findAllWithProduct()) {
                try {
                    stockChangeService.checkAndNotify(productStore);
                } catch (Exception e) {
                    log.error("판매처 상품 ID {} 재고 변화 확인 중 오류", productStore.getProductStoreId(), e);
                }
            }
        } finally {
            isRunning.set(false);
        }
    }
}
