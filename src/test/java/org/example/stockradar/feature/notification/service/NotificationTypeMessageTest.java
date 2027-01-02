package org.example.stockradar.feature.notification.service;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.example.stockradar.config.KafkaConsumerConfig;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.CoolsmsService;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationLog;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.notification.repository.NotificationLogRepository;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** 알림 메시지의 유형(notificationType): 전에 쌓인 메시지를 그대로 읽고, 모르는 유형은 보내지 않고 DLQ로 보낸다 (EmbeddedKafka, #309) */
@SpringBootTest(classes = {KafkaConsumerConfig.class, NotificationDeliveryConsumer.class, KafkaNotificationProducer.class,
        NotificationDeliveryService.class, NotificationLogService.class, NotificationMailService.class, NotificationTypeMessageTest.TemplateConfig.class},
        properties = {
                "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
                "spring.kafka.producer.value-serializer=org.springframework.kafka.support.serializer.JacksonJsonSerializer",
                "spring.kafka.consumer.auto-offset-reset=earliest"
        })
@ImportAutoConfiguration(KafkaAutoConfiguration.class)
@EmbeddedKafka(partitions = 1, topics = {
        "notification-email", "notification-sms", "notification-discord",
        "dlq-notification-email", "dlq-notification-sms", "dlq-notification-discord"})
class NotificationTypeMessageTest {

    /** 유형을 문자열로 쓰던 버전이 실제로 보낸 메시지. %s에 notificationType의 JSON 값이 들어간다 */
    private static final String MESSAGE = """
            {"interestProductId":%d,"productStoreId":7,"channels":["EMAIL"],"memberId":"user@test.com","messageContent":"",\
            "productName":"RTX 5060","productUrl":"https://x","stockStatus":"재고 있음","notificationType":%s}""";

    @Autowired KafkaNotificationProducer producer;
    @Autowired EmbeddedKafkaBroker broker;
    @MockitoBean MemberRepository memberRepository;
    @MockitoBean ProductStoreRepository productStoreRepository;
    @MockitoBean NotificationLogRepository logRepository;
    @MockitoBean JavaMailSender mailSender;
    @MockitoBean CoolsmsService sms;
    @MockitoBean DiscordService discord;

    @TestConfiguration
    static class TemplateConfig {
        @Bean
        SpringTemplateEngine templateEngine() {
            ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
            resolver.setPrefix("templates/");
            resolver.setSuffix(".html");
            resolver.setCharacterEncoding("UTF-8");
            SpringTemplateEngine engine = new SpringTemplateEngine();
            engine.setTemplateResolver(resolver);
            return engine;
        }
    }

    @BeforeEach
    void member() {
        Member member = new Member("user@test.com", "pw", "유저", "01012345678", Role.MEMBER);
        member.linkSocial("discord", "123456789012345678");
        ReflectionTestUtils.setField(member, "memberCode", 1L);
        given(memberRepository.findByMemberId("user@test.com")).willReturn(member);
        given(mailSender.createMimeMessage()).willReturn(new MimeMessage((Session) null));
    }

    /** 우리 Producer를 거치지 않고 메시지를 넣는다. 타입 헤더는 JacksonJsonSerializer가 붙이는 것과 같다 */
    private void sendRaw(String topic, String json) {
        try (Producer<String, byte[]> raw = new DefaultKafkaProducerFactory<>(
                KafkaTestUtils.producerProps(broker), new StringSerializer(), new ByteArraySerializer()).createProducer()) {
            ProducerRecord<String, byte[]> record = new ProducerRecord<>(topic, json.getBytes(StandardCharsets.UTF_8));
            record.headers().add("__TypeId__", NotificationEvent.class.getName().getBytes(StandardCharsets.UTF_8));
            raw.send(record);
        }
    }

    /** 토픽을 처음부터 읽어 조건에 맞는 메시지를 찾는다. 10초 안에 없으면 null */
    private String find(String topic, Predicate<String> condition) {
        Map<String, Object> props = KafkaTestUtils.consumerProps(broker, "find-" + System.nanoTime(), false);
        props.put("auto.offset.reset", "earliest");
        try (Consumer<String, byte[]> consumer = new DefaultKafkaConsumerFactory<>(
                props, new StringDeserializer(), new ByteArrayDeserializer()).createConsumer()) {
            broker.consumeFromAnEmbeddedTopic(consumer, topic);
            long deadline = System.currentTimeMillis() + 10_000;
            while (System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, byte[]> r : KafkaTestUtils.getRecords(consumer, Duration.ofMillis(500))) {
                    String value = new String(r.value(), StandardCharsets.UTF_8);
                    if (condition.test(value)) {
                        return value;
                    }
                }
            }
            return null;
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "stockChange  | STOCK_CHANGE | [StockRadar] 재고 변경: RTX 5060 · 재고 있음 | 관심 제품 재고 상태 변경 알림",
            "targetPrice  | TARGET_PRICE | [StockRadar] 목표가 도달: RTX 5060 · 재고 있음 | 관심 제품 목표가 도달 알림",
            "restockAtTarget | RESTOCK_AT_TARGET | [StockRadar] 목표가 이하로 재입고: RTX 5060 · 재고 있음 | 목표가 이하로 다시 들어왔습니다",
            "registration | REGISTRATION | [StockRadar] 관심 제품 등록: RTX 5060 | 관심 제품 등록 완료"})
    void 전에_쌓인_메시지를_읽어_유형에_맞게_보내고_기록한다(String type, NotificationType logged, String subject, String header) throws Exception {
        sendRaw("notification-email", MESSAGE.formatted(1, '"' + type + '"'));

        ArgumentCaptor<NotificationLog> log = ArgumentCaptor.forClass(NotificationLog.class);
        verify(logRepository, timeout(10_000)).save(log.capture());
        assertThat(log.getValue().getType()).isEqualTo(logged);
        ArgumentCaptor<MimeMessage> mail = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(mail.capture());
        assertThat(mail.getValue().getSubject()).isEqualTo(subject);
        java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
        mail.getValue().getDataHandler().writeTo(body);
        assertThat(body.toString(StandardCharsets.UTF_8)).contains(header);
    }

    @ParameterizedTest
    @CsvSource({"STOCK_CHANGE, stockChange, 11", "TARGET_PRICE, targetPrice, 12", "REGISTRATION, registration, 13",
            "RESTOCK_AT_TARGET, restockAtTarget, 14"})
    void 새로_보내는_메시지의_형식은_eventId가_더해진_것_말고는_전과_같다(NotificationType type, String name, long id) {
        producer.sendNotification(NotificationEvent.builder()
                .interestProductId(id).productStoreId(7L).channels(List.of(NotificationChannel.EMAIL)).memberId("user@test.com")
                .messageContent("").productName("RTX 5060").productUrl("https://x").stockStatus("재고 있음")
                .notificationType(type).eventId("e-" + id).build());

        assertThat(find("notification-email", v -> v.contains("\"interestProductId\":" + id + ",")))
                .isEqualTo(MESSAGE.formatted(id, '"' + name + '"').replaceFirst("}$", ",\"eventId\":\"e-" + id + "\"}"));
        // 앱의 소비자도 이 메시지를 받는다. 처리가 끝나기 전에 넘어가면 다음 테스트의 mock에 호출이 섞인다
        // 두 번: 시작(PENDING)과 결과(SENT). 저장소가 mock이라 결과도 새로 저장한다
        verify(logRepository, timeout(10_000).times(2)).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"stockChang\"", "\"STOCK_CHANGE\"", "\"\"", "null", "없음"})
    void 모르거나_빈_유형은_어느_채널로도_보내지_않고_DLQ로_보낸다(String type) {
        long id = 1_000 + Math.abs(type.hashCode() % 1_000_000);
        String json = type.equals("없음")
                ? MESSAGE.formatted(id, "null").replace(",\"notificationType\":null", "")
                : MESSAGE.formatted(id, type);
        List<String> topics = List.of("notification-email", "notification-sms", "notification-discord");

        topics.forEach(topic -> sendRaw(topic, json));

        List<String> dead = topics.stream()
                .map(topic -> find("dlq-" + topic, v -> v.contains("\"interestProductId\":" + id + ","))).toList();
        verifyNoInteractions(mailSender, sms, discord, logRepository);
        assertThat(dead).doesNotContainNull();
    }
}
