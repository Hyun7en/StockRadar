package org.example.stockradar.feature.demo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 예시 데이터로 운영하는 공개 서버(ADR 0020)에서만 도는 정리 작업. app.demo.enabled가 켜져 있을 때만 만들어진다 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty("app.demo.enabled")
public class DemoCleanupScheduler {

    /** 5분마다 재고가 바뀌는 예시 상품의 주소. crawlingServer/demo.py가 붙이는 코드와 맞춘다 */
    public static final String TRIAL_PRODUCT_URL = "%/about?item=%-fast";

    private final InterestProductRepository interestProductRepository;

    /** 재입고 알림을 한 번 보냈으면 해제한다. 두면 등록해 두고 떠난 방문자에게 메일이 하루 종일 간다 (#195, #201) */
    @Scheduled(cron = "30 * * * * *")
    @Transactional
    public void releaseTrialInterests() {
        int released = interestProductRepository.deleteAfterRestockNotified(TRIAL_PRODUCT_URL);
        if (released > 0) {
            log.info("체험 상품의 관심 등록 {}건 자동 해제", released);
        }
    }
}
