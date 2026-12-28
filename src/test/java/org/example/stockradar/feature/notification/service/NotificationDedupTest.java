package org.example.stockradar.feature.notification.service;

import jakarta.persistence.EntityManager;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.example.stockradar.config.KafkaConsumerConfig;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.service.CoolsmsService;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.product.entity.Category;
import org.example.stockradar.feature.product.entity.Product;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.entity.Store;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** 같은 알림을 두 번 보내지 않는지 실제 소비자 설정과 실제 MySQL의 notification_log로 확인한다 (#311, ADR 0031, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        "spring.kafka.producer.value-serializer=org.springframework.kafka.support.serializer.JacksonJsonSerializer",
        "spring.kafka.consumer.auto-offset-reset=earliest"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@ImportAutoConfiguration(KafkaAutoConfiguration.class)
@Import({KafkaConsumerConfig.class, NotificationDeliveryConsumer.class, NotificationDeliveryService.class, NotificationLogService.class})
@EmbeddedKafka(partitions = 1, topics = {
        "notification-email", "notification-sms", "notification-discord", "dlq-notification-email"})
class NotificationDedupTest {

    private static final String EMAIL = "notification-email";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired EmbeddedKafkaBroker broker;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;
    @MockitoSpyBean NotificationLogService logService;
    @MockitoBean EmailService email;
    @MockitoBean CoolsmsService sms;
    @MockitoBean DiscordService discord;

    private final String eventId = UUID.randomUUID().toString();
    private String memberId;
    private Long productStoreId;

    @BeforeEach
    void setUp() {
        given(email.sendEmailNotification(any(), any(), any(), any(), any())).willReturn(true);
        given(sms.sendSmsNotification(any(), any(), any(), any(), any())).willReturn(true);
        String key = String.valueOf(System.nanoTime());
        memberId = member(key + "@test.com");
        productStoreId = tx.execute(status -> {
            Category category = Category.builder().categoryName("GPU" + key).build();
            em.persist(category);
            Store store = Store.builder().name("컴퓨존" + key).build();
            em.persist(store);
            Product product = Product.builder().productName("RTX 5070").modelName(key).category(category).build();
            em.persist(product);
            ProductStore ps = ProductStore.builder().product(product).store(store).productUrl("https://x/" + key)
                    .availability(1).currentPrice(900_000L).lastUpdated(LocalDateTime.now()).build();
            em.persist(ps);
            return ps.getProductStoreId();
        });
    }

    private String member(String id) {
        tx.executeWithoutResult(status -> {
            Member member = new Member(id, "pw", String.valueOf(System.nanoTime()), "01012345678", Role.MEMBER);
            member.linkSocial("discord", String.valueOf(System.nanoTime()));
            em.persist(member);
        });
        return id;
    }

    /** eventId가 null이면 필드가 없는 전 형식의 메시지 */
    private String message(String eventId, String memberId) {
        return """
                {"interestProductId":1,"productStoreId":%d,"channels":["EMAIL"],"memberId":"%s","messageContent":"",\
                "productName":"RTX 5070","productUrl":"https://x","stockStatus":"재고 있음","notificationType":"stockChange"%s}"""
                .formatted(productStoreId, memberId, eventId == null ? "" : ",\"eventId\":\"" + eventId + "\"");
    }

    /** 넣은 순서대로 처리되게, 전송을 마쳐야 닫히는 KafkaProducer를 쓴다 (DefaultKafkaProducerFactory의 close()는 기다리지 않는다) */
    private void send(String topic, String json) {
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(
                KafkaTestUtils.producerProps(broker), new StringSerializer(), new StringSerializer())) {
            ProducerRecord<String, String> record = new ProducerRecord<>(topic, json);
            record.headers().add("__TypeId__", NotificationEvent.class.getName().getBytes(StandardCharsets.UTF_8));
            producer.send(record);
        }
    }

    /** 토픽의 메시지는 차례로 처리되므로, 다른 회원의 메시지를 뒤에 넣고 그것이 나가면 앞의 것은 모두 끝난 것이다 */
    private void awaitEmailTopicDone() {
        String marker = member("marker" + System.nanoTime() + "@test.com");
        send(EMAIL, message(null, marker));
        verify(email, timeout(20_000).atLeastOnce()).sendEmailNotification(eq(marker), any(), any(), any(), any());
    }

    private void verifyEmails(int count) {
        verify(email, times(count)).sendEmailNotification(eq(memberId), any(), any(), any(), any());
    }

    /** 이 회원의 발송 이력을 "채널 상태"로 */
    private List<String> logs() {
        return jdbc.queryForList("""
                SELECT CONCAT(l.channel, ' ', l.status) FROM notification_log l JOIN member m ON m.member_code = l.member_code
                WHERE m.member_id = ? ORDER BY l.channel""", String.class, memberId);
    }

    private long dlqCount() {
        Map<String, Object> props = KafkaTestUtils.consumerProps(broker, "dlq-" + System.nanoTime(), false);
        props.put("auto.offset.reset", "earliest");
        try (Consumer<String, String> dlq = new DefaultKafkaConsumerFactory<>(
                props, new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            broker.consumeFromAnEmbeddedTopic(dlq, "dlq-" + EMAIL);
            long count = 0;
            for (ConsumerRecord<String, String> r : KafkaTestUtils.getRecords(dlq, Duration.ofSeconds(2))) {
                count += r.value().contains(memberId) ? 1 : 0;
            }
            return count;
        }
    }

    @Test
    void 같은_이벤트를_두_번_받아도_한_번만_보내고_이력은_한_줄이다() {
        send(EMAIL, message(eventId, memberId));
        send(EMAIL, message(eventId, memberId));
        awaitEmailTopicDone();

        verifyEmails(1);
        assertThat(logs()).containsExactly("EMAIL SENT");
    }

    @Test
    void 같은_이벤트라도_채널마다_따로_보낸다() {
        send(EMAIL, message(eventId, memberId));
        send("notification-sms", message(eventId, memberId));
        send("notification-discord", message(eventId, memberId));
        awaitEmailTopicDone();

        verify(logService, timeout(20_000).times(3)).recordSent(argThat(e -> memberId.equals(e.getMemberId())), any());
        verifyEmails(1);
        verify(sms, times(1)).sendSmsNotification(any(), any(), any(), any(), any());
        verify(discord, times(1)).sendDirectMessageNotification(any(), any(), any(), any(), any());
    }

    @Test
    void 보낸_뒤_이력_저장이_실패해도_다시_보내지_않는다() {
        willThrow(new DataAccessResourceFailureException("db down"))
                .given(logService).recordSent(argThat(e -> e != null && memberId.equals(e.getMemberId())), any());

        send(EMAIL, message(eventId, memberId));
        awaitEmailTopicDone();

        verifyEmails(1);
        assertThat(logs()).containsExactly("EMAIL PENDING");
        assertThat(dlqCount()).isZero();
    }

    @Test
    void 보내는_순간에는_PENDING이_이미_커밋되어_있다() {
        List<String> whileSending = new CopyOnWriteArrayList<>();
        given(email.sendEmailNotification(eq(memberId), any(), any(), any(), any())).willAnswer(call -> {
            whileSending.addAll(logs());  // 다른 커넥션으로 읽어 커밋된 것만 보인다
            return true;
        });

        send(EMAIL, message(eventId, memberId));
        awaitEmailTopicDone();

        assertThat(whileSending).containsExactly("EMAIL PENDING");
        assertThat(logs()).containsExactly("EMAIL SENT");
    }

    @Test
    void 시작을_기록하지_못하면_보내지_않고_재시도한다() {
        willThrow(new DataAccessResourceFailureException("db down")).willCallRealMethod()
                .given(logService).start(argThat(e -> e != null && memberId.equals(e.getMemberId())), any());

        send(EMAIL, message(eventId, memberId));
        awaitEmailTopicDone();

        verify(logService, times(2)).start(argThat(e -> memberId.equals(e.getMemberId())), any());
        verifyEmails(1);
        assertThat(logs()).containsExactly("EMAIL SENT");
    }

    @Test
    void 첫_발송이_실패하고_재시도로_성공하면_이력은_SENT_한_줄이다() {
        given(email.sendEmailNotification(eq(memberId), any(), any(), any(), any())).willReturn(false, true);

        send(EMAIL, message(eventId, memberId));
        awaitEmailTopicDone();

        verifyEmails(2);
        assertThat(logs()).containsExactly("EMAIL SENT");
    }

    @Test
    void 모두_실패하면_FAILED_한_줄과_DLQ에_남고_다시_넣으면_같은_줄이_SENT가_된다() {
        given(email.sendEmailNotification(eq(memberId), any(), any(), any(), any())).willReturn(false, false, false, false, true);

        send(EMAIL, message(eventId, memberId));
        awaitEmailTopicDone();

        verifyEmails(4);
        assertThat(logs()).containsExactly("EMAIL FAILED");
        assertThat(dlqCount()).isEqualTo(1);

        send(EMAIL, message(eventId, memberId));
        awaitEmailTopicDone();

        verifyEmails(5);
        assertThat(logs()).containsExactly("EMAIL SENT");
    }

    @Test
    void 보내던_중에_앱이_꺼져_PENDING으로_남은_이벤트는_다시_보낸다() {
        jdbc.update("""
                INSERT INTO notification_log (event_id, member_code, product_store_id, type, channel, status, created_at)
                SELECT ?, member_code, ?, 'STOCK_CHANGE', 'EMAIL', 'PENDING', NOW(6) FROM member WHERE member_id = ?""",
                eventId, productStoreId, memberId);

        send(EMAIL, message(eventId, memberId));
        awaitEmailTopicDone();

        verifyEmails(1);
        assertThat(logs()).containsExactly("EMAIL SENT");
    }

    @Test
    void 수신자_정보가_없는_이벤트를_두_번_받아도_FAILED_한_줄이고_DLQ로_가지_않는다() {
        memberId = member("discord_" + System.nanoTime());  // 이메일 형식이 아닌 소셜 회원

        send(EMAIL, message(eventId, memberId));
        send(EMAIL, message(eventId, memberId));
        awaitEmailTopicDone();

        verifyEmails(0);
        assertThat(logs()).containsExactly("EMAIL FAILED");
        assertThat(dlqCount()).isZero();
    }

    @Test
    void eventId가_없는_전_메시지는_전처럼_받을_때마다_보내고_남긴다() {
        send(EMAIL, message(null, memberId));
        send(EMAIL, message(null, memberId));
        awaitEmailTopicDone();

        verifyEmails(2);
        assertThat(logs()).containsExactly("EMAIL SENT", "EMAIL SENT");
    }
}
