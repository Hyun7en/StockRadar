package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

/**
 * 알림 이벤트(notification-events)를 받아 채널별로 나눈다.
 * 예외는 잡지 않고 컨테이너 에러 핸들러(KafkaConsumerConfig.kafkaErrorHandler)에 넘긴다: 재시도 후 DLQ.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class KafkaNotificationConsumer {

    private final NotificationDispatcherService notificationDispatcherService;

    @KafkaListener(topics = KafkaNotificationProducer.TOPIC, groupId = "notification-group")
    public void listen(NotificationEvent event) {
        log.info("Kafka에서 이벤트 수신: type={}, interestProductId={}", event.getNotificationType(), event.getInterestProductId());
        notificationDispatcherService.dispatchNotification(event);
    }
}
