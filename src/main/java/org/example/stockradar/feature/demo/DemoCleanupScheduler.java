package org.example.stockradar.feature.demo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;

/** 예시 데이터로 운영하는 공개 서버(ADR 0020)에서만 도는 정리 작업. app.demo.enabled가 켜져 있을 때만 만들어진다 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty("app.demo.enabled")
public class DemoCleanupScheduler {

    /** 5분마다 재고가 바뀌는 예시 상품의 주소. crawlingServer/demo.py가 붙이는 코드와 맞춘다 */
    static final String TRIAL_PRODUCT_URL = "%/about?item=%-fast";
    static final Duration TRIAL_INTEREST_TTL = Duration.ofHours(1);

    private final InterestProductRepository interestProductRepository;

    /** 등록해 두고 떠난 방문자에게 알림 메일이 하루 종일 가지 않게 한다 (#195) */
    @Scheduled(cron = "30 * * * * *")
    @Transactional
    public void releaseTrialInterests() {
        int released = interestProductRepository.deleteByProductUrlCreatedBefore(
                TRIAL_PRODUCT_URL, LocalDateTime.now().minus(TRIAL_INTEREST_TTL));
        if (released > 0) {
            log.info("체험 상품의 관심 등록 {}건 자동 해제", released);
        }
    }
}
