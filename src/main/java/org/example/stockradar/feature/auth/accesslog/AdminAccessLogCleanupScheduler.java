package org.example.stockradar.feature.auth.accesslog;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** 1년이 지난 관리자 접속기록을 매일 새벽 2시 30분에 지운다 (#283, ADR 0030) */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminAccessLogCleanupScheduler {

    private final AdminAccessLogRepository adminAccessLogRepository;

    @Scheduled(cron = "0 30 2 * * *")
    @Transactional
    public void deleteOldLogs() {
        // 365일로 세면 윤년에 1년에서 하루가 모자란다
        int deleted = adminAccessLogRepository.deleteAccessedBefore(LocalDateTime.now().minusYears(1));
        log.info("1년 지난 관리자 접속기록 삭제: {}건", deleted);
    }
}
