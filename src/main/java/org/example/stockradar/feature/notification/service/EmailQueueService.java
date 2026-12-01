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
public class EmailQueueService {

    private final EmailService emailService;
    private final NotificationLogService notificationLogService;

    // 이메일 전송 요청을 저장할 BlockingQueue
    private final BlockingQueue<NotificationEvent> emailQueue = new LinkedBlockingQueue<>();

    // 동시에 실행할 워커 스레드 수 (환경에 맞게 조정 가능)
    private final int WORKER_COUNT = 5;

    @PostConstruct
    public void startEmailWorkers() {
        for (int i = 0; i < WORKER_COUNT; i++) {
            Thread worker = new Thread(() -> {
                while (true) {
                    try {
                        // 큐에서 이벤트를 꺼내 이메일 전송 실행
                        NotificationEvent event = emailQueue.take();
                        send(event);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    } catch (Exception e) {
                        // 발송 이력 저장 실패 등: 로그만 남기고 워커는 계속 돈다
                        log.error("이메일 워커 처리 실패: {}", e.getMessage());
                    }
                }
            });
            worker.setDaemon(true);
            worker.setName("Email-Worker-" + i);
            worker.start();
        }
    }

    /** 한 건 전송하고 결과를 발송 이력에 남긴다. 실패해도 워커는 계속 돈다. */
    void send(NotificationEvent event) {
        try {
            boolean sent = emailService.sendEmailNotification(
                    event.getEmailAddress(),
                    event.getNotificationType(),
                    event.getProductName(),
                    event.getProductUrl(),
                    event.getStockStatus()
            );
            if (sent) {
                log.info("이메일 전송 완료: {}", event);
                notificationLogService.recordSent(event, NotificationChannel.EMAIL);
            } else {
                notificationLogService.recordFailed(event, NotificationChannel.EMAIL, "메일 서버 전송 실패");
            }
        } catch (Exception e) {
            log.error("이메일 전송 실패: {}", e.getMessage());
            notificationLogService.recordFailed(event, NotificationChannel.EMAIL, e.getMessage());
        }
    }

    // 외부에서 EMAIL 전송 이벤트를 큐에 추가하는 메서드
    public void enqueue(NotificationEvent event) {
        emailQueue.offer(event);
        log.info("이메일 전송 큐에 이벤트 추가: {}", event);
    }
}
