package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * 채널별 알림 토픽을 받아 발송한다. 채널마다 토픽을 나눠서 한 채널의 장애·재시도가 다른 채널을 막지 않는다.
 * 예외는 잡지 않고 컨테이너 에러 핸들러(KafkaConsumerConfig.kafkaErrorHandler)에 넘긴다: 재시도 후 FAILED 기록과 DLQ.
 */
@Component
@RequiredArgsConstructor
public class NotificationDeliveryConsumer {

    private static final String GROUP_ID = "notification-delivery";

    private final NotificationDeliveryService deliveryService;

    @KafkaListener(topics = KafkaNotificationProducer.EMAIL_TOPIC, groupId = GROUP_ID)
    public void email(NotificationEvent event) {
        deliveryService.deliver(NotificationChannel.EMAIL, event);
    }

    @KafkaListener(topics = KafkaNotificationProducer.SMS_TOPIC, groupId = GROUP_ID)
    public void sms(NotificationEvent event) {
        deliveryService.deliver(NotificationChannel.SMS, event);
    }

    @KafkaListener(topics = KafkaNotificationProducer.DISCORD_TOPIC, groupId = GROUP_ID)
    public void discord(NotificationEvent event) {
        deliveryService.deliver(NotificationChannel.DISCORD, event);
    }
}
