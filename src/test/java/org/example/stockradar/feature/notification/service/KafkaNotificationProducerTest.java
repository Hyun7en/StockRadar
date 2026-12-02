package org.example.stockradar.feature.notification.service;

import org.apache.kafka.common.KafkaException;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

class KafkaNotificationProducerTest {

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, NotificationEvent> kafkaTemplate = mock(KafkaTemplate.class);
    private final KafkaNotificationProducer producer = new KafkaNotificationProducer(kafkaTemplate);

    private static NotificationEvent event(NotificationChannel... channels) {
        return NotificationEvent.builder().interestProductId(1L).channels(List.of(channels)).build();
    }

    @Test
    void 채널마다_해당_토픽으로_발행하고_발송_수단이_없는_채널은_건너뛴다() {
        NotificationEvent event = event(NotificationChannel.EMAIL, NotificationChannel.DISCORD, NotificationChannel.WEB_PUSH);
        given(kafkaTemplate.send(anyString(), eq(event)))
                .willReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        producer.sendNotification(event);

        verify(kafkaTemplate).send("notification-email", event);
        verify(kafkaTemplate).send("notification-discord", event);
        verifyNoMoreInteractions(kafkaTemplate);
    }

    @Test
    void 발행에_실패하면_예외를_삼키지_않고_던진다() {
        NotificationEvent event = event(NotificationChannel.EMAIL);
        given(kafkaTemplate.send(KafkaNotificationProducer.EMAIL_TOPIC, event))
                .willReturn(CompletableFuture.failedFuture(new KafkaException("broker down")));

        assertThatThrownBy(() -> producer.sendNotification(event))
                .isInstanceOf(CompletionException.class)
                .hasCauseInstanceOf(KafkaException.class);
    }

    @Test
    void 토픽_이름으로_채널을_찾는다() {
        assertThat(KafkaNotificationProducer.channelOf("notification-sms")).isEqualTo(NotificationChannel.SMS);
        assertThat(KafkaNotificationProducer.channelOf("crawl-results")).isNull();
    }
}
