package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 알림 이벤트를 채널별 토픽(notification-email / -sms / -discord)에 발행한다. 실제 발송은 NotificationDeliveryConsumer.
 * 재시도는 Kafka 클라이언트가 한다 (delivery.timeout.ms 안에서 자동 재전송). 그래도 실패하면 예외를 그대로 던져
 * 호출한 쪽이 알게 한다. 재고 변경 알림은 예외 때문에 '알림 완료' 상태가 갱신되지 않아 다음 주기에 다시 발행된다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class KafkaNotificationProducer {

    public static final String EMAIL_TOPIC = "notification-email";
    public static final String SMS_TOPIC = "notification-sms";
    public static final String DISCORD_TOPIC = "notification-discord";

    private static final Map<NotificationChannel, String> TOPICS = Map.of(
            NotificationChannel.EMAIL, EMAIL_TOPIC,
            NotificationChannel.SMS, SMS_TOPIC,
            NotificationChannel.DISCORD, DISCORD_TOPIC);

    private final KafkaTemplate<String, NotificationEvent> kafkaTemplate;

    /** 토픽 이름으로 채널을 찾는다. 알림 채널 토픽이 아니면 null */
    public static NotificationChannel channelOf(String topic) {
        return TOPICS.entrySet().stream()
                .filter(e -> e.getValue().equals(topic))
                .map(Map.Entry::getKey)
                .findFirst().orElse(null);
    }

    /** 이벤트의 채널마다 해당 토픽으로 발행한다. 발송 수단이 없는 채널(WEB_PUSH)은 건너뛴다. */
    public void sendNotification(NotificationEvent event) {
        for (NotificationChannel channel : event.getChannels()) {
            String topic = TOPICS.get(channel);
            if (topic == null) {
                log.info("{} 채널은 발송 수단이 없어 건너뜀 (interestProductId={})", channel, event.getInterestProductId());
                continue;
            }
            SendResult<String, NotificationEvent> result = kafkaTemplate.send(topic, event).join();
            log.info("Kafka 메시지 전송 성공: {}", result.getRecordMetadata());
        }
    }
}
