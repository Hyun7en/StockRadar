package org.example.stockradar.feature.notification.service;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.example.stockradar.config.KafkaConsumerConfig;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;

/** 채널별 알림 Consumer 실패 처리: 재시도 후 FAILED 기록과 채널 DLQ, 재시도 불가 예외와 깨진 메시지는 바로 DLQ (EmbeddedKafka) */
@SpringBootTest(classes = {KafkaConsumerConfig.class, NotificationDeliveryConsumer.class, KafkaNotificationProducer.class},
        properties = {
                "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
                "spring.kafka.producer.value-serializer=org.springframework.kafka.support.serializer.JacksonJsonSerializer",
                "spring.kafka.consumer.auto-offset-reset=earliest"
        })
@ImportAutoConfiguration(KafkaAutoConfiguration.class)
@EmbeddedKafka(partitions = 1, topics = {
        KafkaNotificationProducer.EMAIL_TOPIC, KafkaNotificationProducer.SMS_TOPIC, KafkaNotificationProducer.DISCORD_TOPIC,
        "dlq-" + KafkaNotificationProducer.EMAIL_TOPIC, "dlq-" + KafkaNotificationProducer.SMS_TOPIC})
class NotificationDeliveryConsumerTest {

    @Autowired KafkaNotificationProducer producer;
    @Autowired EmbeddedKafkaBroker broker;
    @MockitoBean NotificationDeliveryService deliveryService;

    private Consumer<String, byte[]> dlq;

    @BeforeEach
    void subscribeDlq() {
        Map<String, Object> props = KafkaTestUtils.consumerProps(broker, "dlq-test-" + System.nanoTime(), false);
        props.put("auto.offset.reset", "latest");
        dlq = new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), new ByteArrayDeserializer()).createConsumer();
        broker.consumeFromEmbeddedTopics(dlq, "dlq-" + KafkaNotificationProducer.EMAIL_TOPIC, "dlq-" + KafkaNotificationProducer.SMS_TOPIC);
    }

    @AfterEach
    void close() {
        dlq.close();
    }

    private static NotificationEvent event(long interestProductId, NotificationChannel... channels) {
        return NotificationEvent.builder().memberId("user@test.com").interestProductId(interestProductId)
                .channels(List.of(channels))
                .notificationType(NotificationType.STOCK_CHANGE).productName("RTX 5060").productUrl("https://x").stockStatus("재고 있음")
                .build();
    }

    /** DLQ에서 marker를 포함한 메시지가 올 때까지 기다려 "토픽|값" 목록을 돌려준다 */
    private List<String> awaitDlq(String marker) {
        List<String> values = new ArrayList<>();
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline && values.stream().noneMatch(v -> v.contains(marker))) {
            for (ConsumerRecord<String, byte[]> r : KafkaTestUtils.getRecords(dlq, Duration.ofSeconds(1))) {
                values.add(r.topic() + "|" + new String(r.value(), StandardCharsets.UTF_8));
            }
        }
        return values;
    }

    private static NotificationEvent withId(long id) {
        return argThat(e -> e != null && e.getInterestProductId() == id);
    }

    @Test
    void 채널마다_자기_토픽에서_받아_발송한다() {
        producer.sendNotification(event(100L, NotificationChannel.EMAIL, NotificationChannel.SMS, NotificationChannel.DISCORD));

        verify(deliveryService, timeout(10_000)).deliver(eq(NotificationChannel.EMAIL), withId(100L));
        verify(deliveryService, timeout(10_000)).deliver(eq(NotificationChannel.SMS), withId(100L));
        verify(deliveryService, timeout(10_000)).deliver(eq(NotificationChannel.DISCORD), withId(100L));
    }

    @Test
    void 발송_실패는_재시도한_뒤_FAILED를_남기고_채널_DLQ로_보낸다() {
        willThrow(new BusinessException(ErrorCode.NOTIFICATION_SEND_FAILED, "메일 서버 전송 실패"))
                .given(deliveryService).deliver(eq(NotificationChannel.EMAIL), withId(101L));

        producer.sendNotification(event(101L, NotificationChannel.EMAIL));

        assertThat(awaitDlq("\"interestProductId\":101"))
                .anyMatch(v -> v.startsWith("dlq-notification-email|") && v.contains("\"interestProductId\":101"));
        verify(deliveryService, times(4)).deliver(eq(NotificationChannel.EMAIL), withId(101L));  // 최초 1회 + 재시도 3회
        verify(deliveryService).recordFailure(eq(NotificationChannel.EMAIL), withId(101L), contains("메일 서버 전송 실패"));
    }

    @Test
    void 데이터_문제_4xx_BusinessException은_재시도하지_않고_바로_DLQ로_보낸다() {
        willThrow(new BusinessException(ErrorCode.MEMBER_NOT_FOUND))
                .given(deliveryService).deliver(eq(NotificationChannel.SMS), withId(102L));

        producer.sendNotification(event(102L, NotificationChannel.SMS));

        assertThat(awaitDlq("\"interestProductId\":102"))
                .anyMatch(v -> v.startsWith("dlq-notification-sms|"));
        verify(deliveryService, times(1)).deliver(eq(NotificationChannel.SMS), withId(102L));
    }

    @Test
    void JSON이_깨진_메시지는_원본_그대로_DLQ로_보내고_다음_메시지를_처리한다() {
        // 타입 헤더 없는 깨진 바이트 (JacksonJsonSerializer를 거치지 않은 메시지)
        Map<String, Object> props = KafkaTestUtils.producerProps(broker);
        try (Producer<String, byte[]> raw = new DefaultKafkaProducerFactory<>(props, new StringSerializer(), new ByteArraySerializer()).createProducer()) {
            raw.send(new ProducerRecord<>(KafkaNotificationProducer.EMAIL_TOPIC, "{broken-103".getBytes(StandardCharsets.UTF_8)));
        }
        producer.sendNotification(event(104L, NotificationChannel.EMAIL));

        assertThat(awaitDlq("broken-103")).anyMatch(v -> v.equals("dlq-notification-email|{broken-103"));
        verify(deliveryService, timeout(10_000)).deliver(eq(NotificationChannel.EMAIL), withId(104L));
        verify(deliveryService, never()).recordFailure(any(), any(), any());
    }
}
