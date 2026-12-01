package org.example.stockradar.feature.notification.service;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.service.CoolsmsService;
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
public class SmsQueueService {

    private final CoolsmsService coolsmsService;
    private final NotificationLogService notificationLogService;

    // SMS 전송 요청을 저장할 BlockingQueue
    private final BlockingQueue<NotificationEvent> smsQueue = new LinkedBlockingQueue<>();

    // 동시에 실행할 워커 스레드 수 (필요에 따라 조정)
    private final int WORKER_COUNT = 5;

    @PostConstruct
    public void startSmsWorkers() {
        for (int i = 0; i < WORKER_COUNT; i++) {
            Thread worker = new Thread(() -> {
                while (true) {
                    try {
                        NotificationEvent event = smsQueue.take();
                        send(event);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    } catch (Exception e) {
                        // 발송 이력 저장 실패 등: 로그만 남기고 워커는 계속 돈다
                        log.error("SMS 워커 처리 실패: {}", e.getMessage());
                    }
                }
            });
            worker.setDaemon(true);
            worker.setName("SMS-Worker-" + i);
            worker.start();
        }
    }

    /** 한 건 전송하고 결과를 발송 이력에 남긴다. 실패해도 워커는 계속 돈다. */
    void send(NotificationEvent event) {
        try {
            boolean sent = coolsmsService.sendSmsNotification(
                    event.getNotificationType(),
                    event.getPhoneNumber(),
                    event.getProductName(),
                    event.getProductUrl(),
                    event.getStockStatus()
            );
            if (sent) {
                log.info("SMS 전송 완료: {}", event);
                notificationLogService.recordSent(event, NotificationChannel.SMS);
            } else {
                notificationLogService.recordFailed(event, NotificationChannel.SMS, "SMS 서비스 전송 실패");
            }
        } catch (Exception e) {
            log.error("SMS 전송 실패: {}", e.getMessage());
            notificationLogService.recordFailed(event, NotificationChannel.SMS, e.getMessage());
        }
    }

    // 외부에서 SMS 전송 이벤트를 큐에 추가하는 메서드
    public void enqueue(NotificationEvent event) {
        smsQueue.offer(event);
        log.info("SMS 전송 큐에 이벤트 추가: {}", event);
    }
}
