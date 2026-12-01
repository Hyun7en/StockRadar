package org.example.stockradar.feature.notification.service;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.springframework.stereotype.Service;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * @author Hyun7en
 */

@Service
@RequiredArgsConstructor
@Slf4j
public class DiscordQueueService {

    private final DiscordService discordService;
    private final NotificationLogService notificationLogService;

    // Discord 전송 요청을 저장할 BlockingQueue
    private final BlockingQueue<NotificationEvent> discordQueue = new LinkedBlockingQueue<>();

    // 동시에 실행할 워커 스레드 수 (필요에 따라 조정)
    private final int WORKER_COUNT = 5;

    @PostConstruct
    public void startDiscordWorkers() {
        for (int i = 0; i < WORKER_COUNT; i++) {
            Thread worker = new Thread(() -> {
                while (true) {
                    try {
                        NotificationEvent event = discordQueue.take();
                        send(event);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    } catch (Exception e) {
                        // 발송 이력 저장 실패 등: 로그만 남기고 워커는 계속 돈다
                        log.error("Discord 워커 처리 실패: {}", e.getMessage());
                    }
                }
            });
            worker.setDaemon(true);
            worker.setName("Discord-Worker-" + i);
            worker.start();
        }
    }

    /** 한 건 전송 요청. 결과는 JDA 콜백에서 발송 이력에 남긴다. */
    void send(NotificationEvent event) {
        try {
            discordService.sendDirectMessageNotification(
                    event.getNotificationType(),
                    event.getDiscordUserId(),
                    event.getProductName(),
                    event.getProductUrl(),
                    event.getStockStatus(),
                    () -> {
                        log.info("Discord 전송 완료: {}", event);
                        notificationLogService.recordSent(event, NotificationChannel.DISCORD);
                    },
                    error -> {
                        log.error("Discord 전송 실패: {}", error);
                        notificationLogService.recordFailed(event, NotificationChannel.DISCORD, error);
                    }
            );
        } catch (Exception e) {
            log.error("Discord 전송 실패: {}", e.getMessage());
            notificationLogService.recordFailed(event, NotificationChannel.DISCORD, e.getMessage());
        }
    }

    // 외부에서 Discord 전송 이벤트를 큐에 추가하는 메서드
    public void enqueue(NotificationEvent event) {
        discordQueue.offer(event);
        log.info("Discord 전송 큐에 이벤트 추가: {}", event);
    }
}
