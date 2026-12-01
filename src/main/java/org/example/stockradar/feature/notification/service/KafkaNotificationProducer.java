package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

/**
 * 알림 이벤트를 notification-events 토픽에 발행한다.
 * 재시도는 Kafka 클라이언트가 한다 (delivery.timeout.ms 안에서 자동 재전송). 그래도 실패하면 예외를 그대로 던져
 * 호출한 쪽이 알게 한다. 재고 변경 알림은 예외 때문에 '알림 완료' 상태가 갱신되지 않아 다음 주기에 다시 발행된다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class KafkaNotificationProducer {

    public static final String TOPIC = "notification-events";

    private final KafkaTemplate<String, NotificationEvent> kafkaTemplate;

    public void sendNotification(NotificationEvent event) {
        SendResult<String, NotificationEvent> result = kafkaTemplate.send(TOPIC, event).join();
        log.info("Kafka 메시지 전송 성공: {}", result.getRecordMetadata());
    }
}
