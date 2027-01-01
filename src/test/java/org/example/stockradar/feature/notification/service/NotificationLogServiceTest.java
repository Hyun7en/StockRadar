package org.example.stockradar.feature.notification.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.crawl.dto.CrawlResultMessage;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.crawl.service.CrawlIngestService;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationLog;
import org.example.stockradar.feature.notification.entity.NotificationStatus;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.notification.repository.NotificationLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 실제 MySQL 8 + Flyway 스키마의 notification_log에 발송 결과가 남는지 확인한다 (Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({NotificationLogService.class, CrawlIngestService.class})
class NotificationLogServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired NotificationLogService service;
    @Autowired NotificationLogRepository repository;
    @Autowired CrawlIngestService crawlIngestService;
    @Autowired ProductStoreRepository productStoreRepository;
    @Autowired TestEntityManager em;

    private Long memberCode;
    private Long productStoreId;

    @BeforeEach
    void setUp() {
        Member member = em.persist(new Member("user@test.com", "pw", "유저", "01012345678", Role.MEMBER));
        String url = "https://usr.icoda.co.kr/item/view/1616935";
        crawlIngestService.ingest(new CrawlResultMessage("아이코다", "GraphicsCard", "RTX 5060", url, true, 699_000L, java.time.Instant.parse("2026-12-01T00:00:00Z")));
        ProductStore productStore = productStoreRepository.findByProductUrl(url).orElseThrow();
        memberCode = member.getMemberCode();
        productStoreId = productStore.getProductStoreId();
    }

    private NotificationEvent event(NotificationType type) {
        NotificationEvent event = NotificationEvent.builder()
                .productStoreId(productStoreId).notificationType(type).build();
        event.setMemberCode(memberCode);
        return event;
    }

    private List<NotificationLog> saved() {
        em.flush();
        em.clear();
        return repository.findAll();
    }

    @Test
    void 성공한_발송을_채널과_종류와_함께_남긴다() {
        service.recordSent(event(NotificationType.STOCK_CHANGE), NotificationChannel.EMAIL);

        NotificationLog log = saved().get(0);
        assertThat(log.getType()).isEqualTo(NotificationType.STOCK_CHANGE);
        assertThat(log.getChannel()).isEqualTo(NotificationChannel.EMAIL);
        assertThat(log.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(log.getErrorMessage()).isNull();
        assertThat(log.getCreatedAt()).isNotNull();
    }

    @Test
    void 실패는_오류_메시지를_500자까지_남긴다() {
        service.recordFailed(event(NotificationType.REGISTRATION), NotificationChannel.SMS, "x".repeat(600));

        NotificationLog log = saved().get(0);
        assertThat(log.getType()).isEqualTo(NotificationType.REGISTRATION);
        assertThat(log.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(log.getErrorMessage()).hasSize(500);
    }

    @Test
    void 이미_보낸_이벤트는_다시_시작하지_않고_실패로도_바뀌지_않는다() {
        NotificationEvent event = event(NotificationType.STOCK_CHANGE);
        event.setEventId("11111111-1111-1111-1111-111111111111");

        assertThat(service.start(event, NotificationChannel.EMAIL)).isTrue();
        assertThat(saved()).extracting(NotificationLog::getStatus).containsExactly(NotificationStatus.PENDING);
        service.recordSent(event, NotificationChannel.EMAIL);
        assertThat(service.start(event, NotificationChannel.EMAIL)).isFalse();
        service.recordFailed(event, NotificationChannel.EMAIL, "수신자 정보 없음");

        assertThat(saved()).singleElement().satisfies(log -> {
            assertThat(log.getStatus()).isEqualTo(NotificationStatus.SENT);
            assertThat(log.getErrorMessage()).isNull();
        });
        assertThat(service.start(event, NotificationChannel.SMS)).isTrue();  // 채널마다 따로
    }

    @Test
    void 실패한_이벤트를_다시_보내면_같은_줄을_쓰고_오류_메시지를_지운다() {
        NotificationEvent event = event(NotificationType.STOCK_CHANGE);
        event.setEventId("22222222-2222-2222-2222-222222222222");
        service.recordFailed(event, NotificationChannel.EMAIL, "메일 서버 전송 실패");

        assertThat(service.start(event, NotificationChannel.EMAIL)).isTrue();

        assertThat(saved()).singleElement().satisfies(log -> {
            assertThat(log.getStatus()).isEqualTo(NotificationStatus.PENDING);
            assertThat(log.getErrorMessage()).isNull();
        });
    }

    @Test
    void 회원이나_판매처_제품이나_유형을_모르면_남기지_않는다() {
        NotificationEvent noStore = event(NotificationType.STOCK_CHANGE);
        noStore.setProductStoreId(null);
        NotificationEvent noMember = event(NotificationType.STOCK_CHANGE);
        noMember.setMemberCode(null);

        service.recordSent(noStore, NotificationChannel.EMAIL);
        service.recordSent(noMember, NotificationChannel.EMAIL);
        service.recordFailed(event(null), NotificationChannel.EMAIL, "알림 유형이 없는 메시지입니다.");

        assertThat(saved()).isEmpty();
    }
}
