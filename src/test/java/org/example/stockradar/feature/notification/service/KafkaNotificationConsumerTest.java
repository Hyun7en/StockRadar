package org.example.stockradar.feature.notification.service;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.example.stockradar.config.KafkaConsumerConfig;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;

/** 알림 Consumer 실패 처리: 재시도 후 DLQ, 재시도 불가 예외와 깨진 메시지는 바로 DLQ (EmbeddedKafka) */
@SpringBootTest(classes = {KafkaConsumerConfig.class, KafkaNotificationConsumer.class, KafkaNotificationProducer.class},
        properties = {
                "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
                "spring.kafka.producer.value-serializer=org.springframework.kafka.support.serializer.JsonSerializer",
                "spring.kafka.consumer.auto-offset-reset=earliest"
        })
@ImportAutoConfiguration(KafkaAutoConfiguration.class)
@EmbeddedKafka(partitions = 1, topics = {KafkaNotificationProducer.TOPIC, KafkaConsumerConfig.NOTIFICATION_DLQ_TOPIC})
class KafkaNotificationConsumerTest {

    @Autowired KafkaNotificationProducer producer;
    @Autowired EmbeddedKafkaBroker broker;
    @MockitoBean NotificationDispatcherService dispatcher;

    private Consumer<String, byte[]> dlq;

    @BeforeEach
    void subscribeDlq() {
        Map<String, Object> props = KafkaTestUtils.consumerProps("dlq-test-" + System.nanoTime(), "false", broker);
        props.put("auto.offset.reset", "latest");
        dlq = new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), new ByteArrayDeserializer()).createConsumer();
        broker.consumeFromAnEmbeddedTopic(dlq, KafkaConsumerConfig.NOTIFICATION_DLQ_TOPIC);
    }

    @AfterEach
    void close() {
        dlq.close();
    }

    private static NotificationEvent event(long interestProductId) {
        return NotificationEvent.builder().memberId("user@test.com").interestProductId(interestProductId)
                .notificationType("stockChange").productName("RTX 5060").productUrl("https://x").stockStatus("재고 있음")
                .build();
    }

    /** DLQ에서 marker를 포함한 메시지가 올 때까지 기다린다 */
    private List<String> awaitDlq(String marker) {
        List<String> values = new ArrayList<>();
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline && values.stream().noneMatch(v -> v.contains(marker))) {
            for (ConsumerRecord<String, byte[]> r : KafkaTestUtils.getRecords(dlq, Duration.ofSeconds(1))) {
                values.add(new String(r.value(), StandardCharsets.UTF_8));
            }
        }
        return values;
    }

    private static NotificationEvent withId(long id) {
        return argThat(e -> e != null && e.getInterestProductId() == id);
    }

    @Test
    void 처리_중_예외는_재시도한_뒤_DLQ로_보낸다() {
        willThrow(new IllegalStateException("DB 일시 오류")).given(dispatcher).dispatchNotification(any());

        producer.sendNotification(event(101L));

        assertThat(awaitDlq("\"interestProductId\":101")).anyMatch(v -> v.contains("\"interestProductId\":101"));
        verify(dispatcher, times(4)).dispatchNotification(withId(101L));  // 최초 1회 + 재시도 3회
    }

    @Test
    void BusinessException은_재시도하지_않고_바로_DLQ로_보낸다() {
        willThrow(new BusinessException(ErrorCode.MEMBER_NOT_FOUND)).given(dispatcher).dispatchNotification(any());

        producer.sendNotification(event(102L));

        assertThat(awaitDlq("\"interestProductId\":102")).anyMatch(v -> v.contains("\"interestProductId\":102"));
        verify(dispatcher, times(1)).dispatchNotification(withId(102L));
    }

    @Test
    void JSON이_깨진_메시지는_원본_그대로_DLQ로_보내고_다음_메시지를_처리한다() {
        // 타입 헤더 없는 깨진 바이트 (JsonSerializer를 거치지 않은 메시지)
        Map<String, Object> props = KafkaTestUtils.producerProps(broker);
        try (Producer<String, byte[]> raw = new DefaultKafkaProducerFactory<>(props, new StringSerializer(), new ByteArraySerializer()).createProducer()) {
            raw.send(new ProducerRecord<>(KafkaNotificationProducer.TOPIC, "{broken-103".getBytes(StandardCharsets.UTF_8)));
        }
        producer.sendNotification(event(104L));

        assertThat(awaitDlq("broken-103")).anyMatch(v -> v.contains("broken-103"));
        verify(dispatcher, timeout(10_000)).dispatchNotification(withId(104L));
    }
}
