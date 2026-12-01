package org.example.stockradar.feature.notification.service;

import org.apache.kafka.common.KafkaException;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class KafkaNotificationProducerTest {

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, NotificationEvent> kafkaTemplate = mock(KafkaTemplate.class);
    private final KafkaNotificationProducer producer = new KafkaNotificationProducer(kafkaTemplate);

    @Test
    void 발행에_실패하면_예외를_삼키지_않고_던진다() {
        NotificationEvent event = NotificationEvent.builder().interestProductId(1L).build();
        given(kafkaTemplate.send(KafkaNotificationProducer.TOPIC, event))
                .willReturn(CompletableFuture.failedFuture(new KafkaException("broker down")));

        assertThatThrownBy(() -> producer.sendNotification(event))
                .isInstanceOf(CompletionException.class)
                .hasCauseInstanceOf(KafkaException.class);
    }
}
