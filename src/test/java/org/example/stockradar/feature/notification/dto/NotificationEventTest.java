package org.example.stockradar.feature.notification.dto;

import org.apache.kafka.common.header.internals.RecordHeaders;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.serializer.JacksonJsonDeserializer;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 배포하는 순간 토픽에 남아 있던 메시지를 읽고, 새 메시지도 같은 모양으로 보낸다 (#415) */
class NotificationEventTest {

    /** record로 바꾸기 전 클래스가 실제로 만든 메시지 */
    private static final String BEFORE = "{\"interestProductId\":3,\"productStoreId\":7,\"channels\":[\"EMAIL\",\"DISCORD\"],\"memberId\":\"user@test.com\","
            + "\"messageContent\":\"\",\"productName\":\"RTX 5070\",\"productUrl\":\"https://shop/7\",\"stockStatus\":\"재고 있음\","
            + "\"notificationType\":\"stockChange\",\"eventId\":\"0b7e\"}";

    private static final NotificationEvent EVENT = NotificationEvent.builder()
            .interestProductId(3L).productStoreId(7L).channels(List.of(NotificationChannel.EMAIL, NotificationChannel.DISCORD))
            .memberId("user@test.com").messageContent("").productName("RTX 5070").productUrl("https://shop/7").stockStatus("재고 있음")
            .notificationType(NotificationType.STOCK_CHANGE).eventId("0b7e").build();

    private static final NotificationEvent WITH_CONTACT = EVENT.toBuilder()
            .memberCode(5L).phoneNumber("01012345678").emailAddress("mail@test.com").discordUserId("111").build();

    /** KafkaConsumerConfig와 같은 설정으로 읽는다 */
    private static NotificationEvent read(String json) {
        try (JacksonJsonDeserializer<NotificationEvent> deserializer = new JacksonJsonDeserializer<>()) {
            deserializer.configure(Map.of(JacksonJsonDeserializer.TRUSTED_PACKAGES, "org.example.stockradar.feature.notification.dto"), false);
            RecordHeaders headers = new RecordHeaders();
            headers.add("__TypeId__", "org.example.stockradar.feature.notification.dto.NotificationEvent".getBytes(StandardCharsets.UTF_8));
            return deserializer.deserialize("notification-email", headers, json.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void 바꾸기_전_모양의_메시지를_읽는다() {
        assertThat(read(BEFORE)).isEqualTo(EVENT);
    }

    @Test
    void 이벤트_번호가_없던_메시지도_읽는다() {
        assertThat(read(BEFORE.replace(",\"eventId\":\"0b7e\"", ""))).isEqualTo(EVENT.toBuilder().eventId(null).build());
    }

    @Test
    void 보내는_메시지의_모양은_전과_같고_연락처를_싣지_않는다() {
        try (JacksonJsonSerializer<NotificationEvent> serializer = new JacksonJsonSerializer<>()) {
            assertThat(new String(serializer.serialize("notification-email", new RecordHeaders(), WITH_CONTACT), StandardCharsets.UTF_8)).isEqualTo(BEFORE);
        }
    }

    @Test
    void 회원_아이디와_연락처는_로그에_나오지_않는다() {
        assertThat(WITH_CONTACT.toString()).contains("0b7e")
                .doesNotContain("user@test.com", "01012345678", "mail@test.com", "111");
    }
}
