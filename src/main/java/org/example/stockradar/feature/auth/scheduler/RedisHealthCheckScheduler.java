package org.example.stockradar.feature.auth.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.service.RedisHealthService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicBoolean;

/** 5분마다 Redis 연결 상태를 확인한다 (실패가 이어지면 RedisHealthService가 관리자에게 메일) */
@Component
@Slf4j
@RequiredArgsConstructor
public class RedisHealthCheckScheduler {

    private final RedisHealthService redisHealthService;
    private final AtomicBoolean isChecking = new AtomicBoolean(false);

    @Scheduled(cron = "0 */5 * * * *")
    public void scheduledRedisHealthCheck() {
        checkRedisConnection();
    }

    private void checkRedisConnection() {
        if (!isChecking.compareAndSet(false, true)) {
            log.warn("이미 Redis 연결 확인 작업이 실행 중입니다.");
            return;
        }

        try {
            log.info("Redis 연결 상태 확인 시작 - {}", LocalDateTime.now());
            boolean isConnected = redisHealthService.checkRedisConnection();

            if (isConnected) {
                log.info("Redis 연결 상태 정상 [{}]", LocalDateTime.now());
            } else {
                log.error("Redis 연결 실패 - 마지막 확인 시간: {}", LocalDateTime.now());
            }
        } catch (Exception e) {
            log.error("Redis 연결 확인 중 오류 발생: {}", e.getMessage());
        } finally {
            isChecking.set(false);
        }
    }
}
