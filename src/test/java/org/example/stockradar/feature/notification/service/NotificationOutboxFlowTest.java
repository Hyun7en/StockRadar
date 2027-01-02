package org.example.stockradar.feature.notification.service;

import jakarta.persistence.EntityManager;
import org.example.stockradar.config.KafkaConsumerConfig;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.service.CoolsmsService;
import org.example.stockradar.feature.notification.dto.InterestProductRequestDto;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationSetting;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.notification.repository.NotificationOutboxRepository;
import org.example.stockradar.feature.product.entity.Category;
import org.example.stockradar.feature.product.entity.Product;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.entity.Store;
import org.example.stockradar.feature.product.service.StockChangeService;
import org.example.stockradar.feature.product.service.StockTimelineService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** 재고가 바뀐 때부터 메일이 나갈 때까지, 발행이 실패했다가 다시 되는 경우를 실제 MySQL과 내장 Kafka로 확인한다 (#313, ADR 0032, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        "spring.kafka.producer.value-serializer=org.springframework.kafka.support.serializer.JacksonJsonSerializer",
        "spring.kafka.consumer.auto-offset-reset=earliest"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@ImportAutoConfiguration(KafkaAutoConfiguration.class)
@Import({KafkaConsumerConfig.class, NotificationDeliveryConsumer.class, NotificationDeliveryService.class, NotificationLogService.class,
        KafkaNotificationProducer.class, StockChangeService.class, TargetPriceService.class, InterestProductService.class,
        StockTimelineService.class, NotificationSettingService.class, NotificationOutboxService.class})
@EmbeddedKafka(partitions = 1, topics = {"notification-email", "notification-sms", "notification-discord"})
class NotificationOutboxFlowTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired StockChangeService stockChangeService;
    @Autowired TargetPriceService targetPriceService;
    @Autowired InterestProductService interestProductService;
    @Autowired NotificationSettingService settingService;
    @Autowired NotificationOutboxRepository outboxRepository;
    @Autowired KafkaNotificationProducer producer;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;
    @MockitoSpyBean(name = "kafkaTemplate") KafkaTemplate<?, ?> kafkaTemplate;
    @MockitoBean EmailService email;
    @MockitoBean CoolsmsService sms;
    @MockitoBean DiscordService discord;

    /** KafkaTemplate.send를 부를 때마다 트랜잭션이 열려 있었는지 */
    private final List<Boolean> transactionOpenOnSend = new CopyOnWriteArrayList<>();
    private final AtomicInteger sends = new AtomicInteger();
    private int failingSend = -1;
    private Long productStoreId;

    @BeforeEach
    void setUp() {
        given(email.sendEmailNotification(any(), any(), any(), any(), any())).willReturn(true);
        doAnswer(call -> {
            transactionOpenOnSend.add(TransactionSynchronizationManager.isActualTransactionActive());
            if (sends.incrementAndGet() == failingSend) {
                throw new KafkaException("broker down");
            }
            return call.callRealMethod();
        }).when(kafkaTemplate).send(any(String.class), any());
        String key = String.valueOf(System.nanoTime());
        productStoreId = tx.execute(status -> {
            Category category = Category.builder().categoryName("GPU" + key).build();
            em.persist(category);
            Store store = Store.builder().name("컴퓨존" + key).build();
            em.persist(store);
            Product product = Product.builder().productName("RTX 5070").modelName(key).category(category).build();
            em.persist(product);
            ProductStore ps = ProductStore.builder().product(product).store(store).productUrl("https://x/" + key)
                    .availability(1).currentPrice(900_000L).lastUpdated(LocalDateTime.now()).lastNotifiedAvailability(0).build();
            em.persist(ps);
            return ps.getProductStoreId();
        });
    }

    private Member member() {
        return tx.execute(status -> {
            String key = String.valueOf(System.nanoTime());
            Member member = new Member(key + "@test.com", "pw", key, null, Role.MEMBER);
            member.linkSocial("discord", key);
            em.persist(member);
            return member;
        });
    }

    private Member interestedMember(Long targetPrice) {
        Member member = member();
        tx.executeWithoutResult(status -> em.persist(InterestProduct.builder().member(member)
                .productStore(em.getReference(ProductStore.class, productStoreId)).targetPrice(targetPrice).build()));
        return member;
    }

    /** 재고를 확인하고, 저장된 알림을 발행한다. 발행기는 5초마다 저절로 돌지 않게 빈으로 등록하지 않고 직접 부른다 */
    private void checkAndPublish() {
        stockChangeService.checkAndNotify(productStoreId);
        publish(outboxRepository);
    }

    private void publish(NotificationOutboxRepository repository) {
        new NotificationOutboxPublisher(repository, settingService, producer).publish();
    }

    /** 토픽마다 차례로 처리되므로, 다른 회원의 메시지를 뒤에 넣고 그것이 나가면 앞의 것은 모두 끝난 것이다 */
    private void awaitDelivered() {
        Member marker = member();
        producer.sendNotification(NotificationEvent.builder().memberId(marker.getMemberId())
                .channels(List.of(NotificationChannel.EMAIL, NotificationChannel.DISCORD))
                .notificationType(NotificationType.REGISTRATION).build());
        verify(email, timeout(20_000)).sendEmailNotification(eq(marker.getMemberId()), any(), any(), any(), any());
        verify(discord, timeout(20_000)).sendDirectMessageNotification(any(), eq(marker.getDiscordUserId()), any(), any(), any());
    }

    private void verifyOneEmail(Member member) {
        verify(email, times(1)).sendEmailNotification(eq(member.getMemberId()), any(), any(), any(), any());
    }

    @Test
    void 세번째_회원의_발행이_실패해도_회원마다_한_번만_받는다() {
        List<Member> members = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            members.add(interestedMember(null));
        }
        failingSend = 3;

        checkAndPublish();
        checkAndPublish();
        checkAndPublish();

        awaitDelivered();

        members.forEach(this::verifyOneEmail);
    }

    @Test
    void 목표가_이하로_다시_들어오면_메일은_한_통이고_발송_기록에도_그_종류로_남는다() {
        Member member = interestedMember(950_000L);

        checkAndPublish();
        targetPriceService.checkAndNotify(productStoreId);
        publish(outboxRepository);
        awaitDelivered();

        verifyOneEmail(member);
        verify(email).sendEmailNotification(eq(member.getMemberId()), eq(NotificationType.RESTOCK_AT_TARGET), any(), any(), eq("900,000원 (목표가 950,000원)"));
        assertThat(em.createQuery("SELECT l.type FROM NotificationLog l WHERE l.member.memberCode = :code", NotificationType.class)
                .setParameter("code", member.getMemberCode()).getResultList()).containsExactly(NotificationType.RESTOCK_AT_TARGET);
    }

    @Test
    void 채널_하나만_발행에_실패해도_채널마다_한_번만_받는다() {
        Member member = interestedMember(null);
        tx.executeWithoutResult(status -> List.of(NotificationChannel.EMAIL, NotificationChannel.DISCORD).forEach(channel ->
                em.persist(NotificationSetting.builder().member(member).channel(channel).enabled(true).build())));
        failingSend = 2;

        checkAndPublish();
        checkAndPublish();
        awaitDelivered();

        verifyOneEmail(member);
        verify(discord, times(1)).sendDirectMessageNotification(any(), eq(member.getDiscordUserId()), any(), any(), any());
    }

    @Test
    void 발행하고_지우기_전에_꺼져_다시_발행해도_한_번만_받는다() {
        Member member = interestedMember(null);
        stockChangeService.checkAndNotify(productStoreId);
        NotificationOutboxRepository dying = mock(NotificationOutboxRepository.class, delegatesTo(outboxRepository));
        doThrow(new IllegalStateException("앱이 꺼짐")).when(dying).deleteByIds(any());

        assertThatThrownBy(() -> publish(dying)).isInstanceOf(IllegalStateException.class);
        publish(outboxRepository);
        awaitDelivered();

        verifyOneEmail(member);
        assertThat(outboxRepository.count()).isZero();
    }

    @Test
    void 트랜잭션_안에서는_Kafka를_부르지_않는다() {
        // 목표가보다 비싸게 들어온 뒤 내려와야 재고 알림과 목표가 알림이 따로 나간다 (#324)
        interestedMember(850_000L);
        checkAndPublish();
        tx.executeWithoutResult(status -> {
            ProductStore ps = em.find(ProductStore.class, productStoreId);
            ps.applyCrawl(ps.getProduct(), ps.getStore(), ps.getAvailability(), 850_000L, ps.getLastUpdated());
        });
        targetPriceService.checkAndNotify(productStoreId);
        InterestProductRequestDto request = new InterestProductRequestDto();
        request.setProductStoreId(productStoreId);
        Member newcomer = member();
        interestProductService.registerInterestProduct(request, newcomer);
        publish(outboxRepository);

        verify(email, timeout(20_000)).sendEmailNotification(eq(newcomer.getMemberId()), any(), any(), any(), any());
        assertThat(transactionOpenOnSend).hasSize(3).containsOnly(false);
    }
}
