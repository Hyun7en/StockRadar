package org.example.stockradar.feature.notification.service;

import jakarta.persistence.EntityManager;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.notification.dto.InterestProductRequestDto;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationSetting;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.example.stockradar.feature.notification.repository.NotificationOutboxRepository;
import org.example.stockradar.feature.product.StockChangedEvent;
import org.example.stockradar.feature.product.entity.Category;
import org.example.stockradar.feature.product.entity.Product;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.entity.Store;
import org.example.stockradar.feature.product.service.StockChangeService;
import org.example.stockradar.feature.product.service.StockTimelineService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.KafkaException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/** 보낼 알림을 저장하고 발행하는 규칙을 실제 MySQL에서 확인한다 (#313, ADR 0032, Docker 필요). Kafka까지는 NotificationOutboxFlowTest */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({StockChangeService.class, TargetPriceService.class, InterestProductService.class, StockTimelineService.class,
        NotificationSettingService.class, NotificationOutboxService.class})
class NotificationOutboxTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired StockChangeService stockChangeService;
    @Autowired TargetPriceService targetPriceService;
    @Autowired InterestProductService interestProductService;
    @Autowired NotificationSettingService settingService;
    @Autowired NotificationOutboxRepository outboxRepository;
    @Autowired InterestProductRepository interestProductRepository;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean NotificationOutboxService outboxService;

    private final KafkaNotificationProducer producer = mock(KafkaNotificationProducer.class);
    private final List<NotificationEvent> published = new ArrayList<>();
    private NotificationOutboxPublisher publisher;
    private Long productStoreId;

    /** 품절로 알린 뒤 재고가 들어온 제품. 900,000원 */
    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM notification_outbox");
        // 5초마다 저절로 돌지 않게 빈으로 등록하지 않고 직접 부른다
        publisher = new NotificationOutboxPublisher(outboxRepository, settingService, producer);
        willAnswer(call -> published.add(call.getArgument(0))).given(producer).sendNotification(any());
        String key = UUID.randomUUID().toString();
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
            String key = UUID.randomUUID().toString();
            Member member = new Member(key + "@test.com", "pw", key.substring(0, 12), null, Role.MEMBER);
            em.persist(member);
            return member;
        });
    }

    private Member interested(Long targetPrice) {
        Member member = member();
        tx.executeWithoutResult(status -> em.persist(InterestProduct.builder().member(member)
                .productStore(em.getReference(ProductStore.class, productStoreId)).targetPrice(targetPrice).build()));
        return member;
    }

    private void channels(Member member, NotificationChannel... enabled) {
        tx.executeWithoutResult(status -> {
            em.createQuery("DELETE FROM NotificationSetting s WHERE s.member.memberCode = :code")
                    .setParameter("code", member.getMemberCode()).executeUpdate();
            for (NotificationChannel channel : List.of(NotificationChannel.EMAIL, NotificationChannel.SMS, NotificationChannel.DISCORD)) {
                em.persist(NotificationSetting.builder().member(member).channel(channel).enabled(List.of(enabled).contains(channel)).build());
            }
        });
    }

    private void product(Consumer<ProductStore> change) {
        tx.executeWithoutResult(status -> change.accept(em.find(ProductStore.class, productStoreId)));
    }

    /** 방금 수집한 재고와 가격을 저장하고 확인한다 */
    private void collected(int availability, long price) {
        product(ps -> {
            ps.setAvailability(availability);
            ps.setCurrentPrice(price);
            ps.setLastUpdated(LocalDateTime.now());
        });
        stockChangeService.checkAndNotify(productStoreId);
        targetPriceService.checkAndNotify(productStoreId);
    }

    private void minutesPassed(int minutes) {
        product(ps -> ps.setLastUpdated(LocalDateTime.now().minusMinutes(minutes)));
    }

    private int rows() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notification_outbox", Integer.class);
    }

    private Integer lastNotified() {
        return jdbc.queryForObject("SELECT last_notified_availability FROM product_store WHERE product_store_id = ?", Integer.class, productStoreId);
    }

    private List<String> publishedStatuses() {
        return published.stream().map(NotificationEvent::getStockStatus).toList();
    }

    // ───────────── 저장 ─────────────

    @Test
    void 재고가_바뀌면_관심_등록한_회원마다_다른_번호로_알리고_줄을_지운다() {
        Member a = interested(null);
        Member b = interested(null);

        stockChangeService.checkAndNotify(productStoreId);
        assertThat(rows()).isEqualTo(2);
        publisher.publish();

        assertThat(published).extracting(NotificationEvent::getMemberId).containsExactly(a.getMemberId(), b.getMemberId());
        assertThat(published).extracting(NotificationEvent::getEventId).doesNotHaveDuplicates()
                .allSatisfy(id -> assertThat(UUID.fromString(id)).isNotNull());
        assertThat(published).allSatisfy(event -> {
            assertThat(event.getNotificationType()).isEqualTo(NotificationType.STOCK_CHANGE);
            assertThat(event.getStockStatus()).isEqualTo("재고 있음");
            assertThat(event.getProductName()).isEqualTo("RTX 5070");
            assertThat(event.getProductUrl()).startsWith("https://x/");
            assertThat(event.getProductStoreId()).isEqualTo(productStoreId);
            assertThat(event.getChannels()).containsExactly(NotificationChannel.EMAIL);
        });
        assertThat(rows()).isZero();
        assertThat(lastNotified()).isEqualTo(1);
    }

    @Test
    void 알림을_저장한_뒤에_실패하면_알림과_재고_상태가_함께_되돌아간다() {
        interested(null);
        // 저장까지는 실제로 하고 던진다. 트랜잭션이 있어야 부를 수 있는 메서드라 가짜 동작도 트랜잭션 안에서 정한다
        tx.executeWithoutResult(status -> willAnswer(call -> {
            call.callRealMethod();
            throw new IllegalStateException("db down");
        }).given(outboxService).onStockChanged(any()));

        assertThatThrownBy(() -> stockChangeService.checkAndNotify(productStoreId)).isInstanceOf(IllegalStateException.class);

        assertThat(rows()).isZero();
        assertThat(lastNotified()).isZero();
    }

    @Test
    void 목표가도_알림과_알린_시각이_함께_저장되고_함께_되돌아간다() {
        Member member = interested(950_000L);
        tx.executeWithoutResult(status -> willAnswer(call -> {
            call.callRealMethod();
            throw new IllegalStateException("db down");
        }).willCallRealMethod().given(outboxService).saveTargetPrice(any()));

        assertThatThrownBy(() -> targetPriceService.checkAndNotify(productStoreId)).isInstanceOf(IllegalStateException.class);
        assertThat(rows()).isZero();
        assertThat(targetNotifiedAt(member)).isNull();

        targetPriceService.checkAndNotify(productStoreId);
        assertThat(rows()).isEqualTo(1);
        assertThat(targetNotifiedAt(member)).isNotNull();
    }

    private LocalDateTime targetNotifiedAt(Member member) {
        return jdbc.queryForObject("SELECT target_notified_at FROM interest_products WHERE member_code = ?", LocalDateTime.class, member.getMemberCode());
    }

    @Test
    void 등록_확인은_등록과_함께_저장되고_문자를_켰어도_메일로만_보낸다() {
        Member member = member();
        channels(member, NotificationChannel.EMAIL, NotificationChannel.SMS);
        InterestProductRequestDto request = new InterestProductRequestDto(productStoreId, null);

        tx.executeWithoutResult(status -> {
            interestProductService.registerInterestProduct(request, member);
            status.setRollbackOnly();
        });
        assertThat(rows()).isZero();

        interestProductService.registerInterestProduct(request, member);
        publisher.publish();

        assertThat(published).singleElement().satisfies(event -> {
            assertThat(event.getNotificationType()).isEqualTo(NotificationType.REGISTRATION);
            assertThat(event.getChannels()).containsExactly(NotificationChannel.EMAIL);
        });
    }

    @Test
    void 이메일_알림을_끈_회원에게는_등록_확인_메일도_보내지_않는다() {
        Member member = member();
        channels(member, NotificationChannel.DISCORD);

        interestProductService.registerInterestProduct(new InterestProductRequestDto(productStoreId, null), member);
        publisher.publish();

        assertThat(published).allSatisfy(event -> assertThat(event.getChannels()).isEmpty());  // 발행할 토픽이 없다
        assertThat(rows()).isZero();
    }

    // ───────────── 지금도 맞는 것만 보낸다 (ADR 0018) ─────────────

    @Test
    void 확인한_지_10분이_지난_재고는_보내지_않고_다시_확인되면_보낸다() {
        interested(null);
        stockChangeService.checkAndNotify(productStoreId);
        minutesPassed(11);

        publisher.publish();
        assertThat(published).isEmpty();
        assertThat(rows()).isEqualTo(1);

        collected(1, 900_000);  // 재고 상태는 이미 '알림'이라 새 줄은 생기지 않는다
        publisher.publish();
        assertThat(publishedStatuses()).containsExactly("재고 있음");
    }

    @Test
    void 발행하지_못한_사이_재고가_여러_번_바뀌면_마지막_것만_보낸다() {
        interested(null);
        collected(1, 900_000);
        collected(0, 900_000);
        collected(1, 900_000);

        publisher.publish();
        assertThat(publishedStatuses()).containsExactly("재고 있음");

        collected(0, 900_000);
        publisher.publish();
        assertThat(publishedStatuses()).containsExactly("재고 있음", "재고 없음");
    }

    @Test
    void 저장한_재고와_지금_재고가_다르면_보내지_않는다() {
        interested(null);
        stockChangeService.checkAndNotify(productStoreId);
        product(ps -> ps.setAvailability(0));  // 수집은 저장됐고 확인은 아직

        publisher.publish();

        assertThat(published).isEmpty();
    }

    @Test
    void 목표가_알림은_보낼_때의_가격으로_쓰고_조건이_맞지_않으면_기다린다() {
        interested(850_000L);
        product(ps -> ps.setLastNotifiedAvailability(1));
        collected(1, 850_000);

        product(ps -> ps.setAvailability(0));
        publisher.publish();
        product(ps -> {
            ps.setAvailability(1);
            ps.setCurrentPrice(860_000L);
        });
        publisher.publish();
        product(ps -> ps.setLastUpdated(LocalDateTime.now().minusMinutes(11)));
        publisher.publish();
        assertThat(published).isEmpty();
        assertThat(rows()).isEqualTo(1);

        product(ps -> {
            ps.setCurrentPrice(840_000L);
            ps.setLastUpdated(LocalDateTime.now());
        });
        publisher.publish();
        assertThat(publishedStatuses()).containsExactly("840,000원 (목표가 850,000원)");
        assertThat(published.get(0).getNotificationType()).isEqualTo(NotificationType.TARGET_PRICE);
    }

    // ───────────── 목표가 이하로 다시 들어오면 하나만 (#324) ─────────────

    private List<String> publishedTypes() {
        return published.stream().map(event -> event.getNotificationType().name()).toList();
    }

    @Test
    void 목표가_이하로_다시_들어오면_알림은_하나다() {
        Member member = interested(950_000L);
        Member noTarget = interested(null);

        collected(1, 900_000);
        publisher.publish();
        collected(1, 890_000);
        publisher.publish();

        assertThat(published).extracting(NotificationEvent::getMemberId).containsExactly(member.getMemberId(), noTarget.getMemberId());
        assertThat(publishedTypes()).containsExactly("RESTOCK_AT_TARGET", "STOCK_CHANGE");
        assertThat(publishedStatuses()).containsExactly("900,000원 (목표가 950,000원)", "재고 있음");
        assertThat(targetNotifiedAt(member)).isNotNull();
    }

    @Test
    void 재고를_확인한_직후에_발행기가_돌아도_목표가_알림이_따로_나가지_않는다() {
        interested(950_000L);

        stockChangeService.checkAndNotify(productStoreId);
        publisher.publish();
        targetPriceService.checkAndNotify(productStoreId);
        publisher.publish();

        assertThat(publishedTypes()).containsExactly("RESTOCK_AT_TARGET");
    }

    @Test
    void 목표가보다_비싸게_다시_들어오면_재고_알림만_가고_내려오면_목표가_알림이_간다() {
        Member member = interested(850_000L);

        collected(1, 900_000);
        publisher.publish();
        assertThat(publishedTypes()).containsExactly("STOCK_CHANGE");
        assertThat(targetNotifiedAt(member)).isNull();

        collected(1, 850_000);
        publisher.publish();
        assertThat(publishedTypes()).containsExactly("STOCK_CHANGE", "TARGET_PRICE");
    }

    @Test
    void 목표가를_알린_제품이_품절됐다가_목표가_이하로_다시_들어와도_하나다() {
        interested(950_000L);
        product(ps -> ps.setLastNotifiedAvailability(1));
        collected(1, 900_000);
        publisher.publish();

        collected(0, 900_000);
        publisher.publish();
        collected(1, 900_000);
        publisher.publish();

        assertThat(publishedTypes()).containsExactly("TARGET_PRICE", "STOCK_CHANGE", "RESTOCK_AT_TARGET");
    }

    @Test
    void 발행하기_전에_목표가보다_오르면_재고_알림으로_가고_다음에_내려오면_다시_알린다() {
        interested(950_000L);
        collected(1, 900_000);
        collected(1, 960_000);

        publisher.publish();
        assertThat(publishedTypes()).containsExactly("STOCK_CHANGE");

        collected(1, 940_000);
        publisher.publish();
        assertThat(publishedTypes()).containsExactly("STOCK_CHANGE", "TARGET_PRICE");
    }

    @Test
    void 재고_알림_저장이_실패하면_목표가를_알린_시각도_되돌아간다() {
        Member member = interested(950_000L);
        tx.executeWithoutResult(status -> willAnswer(call -> {
            call.callRealMethod();
            throw new IllegalStateException("db down");
        }).given(outboxService).onStockChanged(any()));

        assertThatThrownBy(() -> stockChangeService.checkAndNotify(productStoreId)).isInstanceOf(IllegalStateException.class);

        assertThat(targetNotifiedAt(member)).isNull();
    }

    @Test
    void 목표가를_바꾸면_전_알림은_나가지_않고_새_목표가로_한_번만_알린다() {
        Member member = interested(850_000L);
        product(ps -> ps.setLastNotifiedAvailability(1));
        collected(1, 840_000);
        interestProductService.changeTargetPrice(productStoreId, member.getMemberId(), 830_000L);

        publisher.publish();
        assertThat(published).isEmpty();

        collected(1, 820_000);
        publisher.publish();
        assertThat(publishedStatuses()).containsExactly("820,000원 (목표가 830,000원)");
        assertThat(rows()).isZero();
    }

    @Test
    void 관심_제품을_지우면_보낼_알림도_사라진다() {
        Member member = interested(null);
        stockChangeService.checkAndNotify(productStoreId);

        interestProductService.deleteInterestProduct(productStoreId, member.getMemberId());

        assertThat(rows()).isZero();
        publisher.publish();
        assertThat(published).isEmpty();
    }

    @Test
    void 저장한_뒤에_끈_채널로는_보내지_않고_모두_껐으면_줄만_지운다() {
        Member some = interested(null);
        Member none = interested(null);
        channels(some, NotificationChannel.EMAIL, NotificationChannel.DISCORD);
        stockChangeService.checkAndNotify(productStoreId);
        channels(some, NotificationChannel.DISCORD);
        channels(none);

        publisher.publish();

        assertThat(published).filteredOn(e -> e.getMemberId().equals(some.getMemberId())).singleElement()
                .satisfies(e -> assertThat(e.getChannels()).containsExactly(NotificationChannel.DISCORD));
        assertThat(published).filteredOn(e -> e.getMemberId().equals(none.getMemberId()))
                .allSatisfy(e -> assertThat(e.getChannels()).isEmpty());
        assertThat(rows()).isZero();
    }

    // ───────────── 실패와 겹침 ─────────────

    /** 이 회원의 발행만 실패한다 */
    private void failFor(Member... members) {
        List<String> ids = List.of(members).stream().map(Member::getMemberId).toList();
        willAnswer(call -> {
            NotificationEvent event = call.getArgument(0);
            if (ids.contains(event.getMemberId())) {
                throw new KafkaException("broker down");
            }
            return published.add(event);
        }).given(producer).sendNotification(any());
    }

    @Test
    void 하나가_실패해도_나머지는_나가고_다음_회차에_같은_번호로_다시_보낸다() {
        Member a = interested(null);
        Member b = interested(null);
        stockChangeService.checkAndNotify(productStoreId);
        String eventId = jdbc.queryForObject("""
                SELECT o.event_id FROM notification_outbox o JOIN interest_products i ON i.id = o.interest_product_id
                WHERE i.member_code = ?""", String.class, a.getMemberCode());
        failFor(a);

        publisher.publish();
        assertThat(published).extracting(NotificationEvent::getMemberId).containsExactly(b.getMemberId());

        failFor();
        publisher.publish();
        assertThat(published).hasSize(2).last().satisfies(event -> {
            assertThat(event.getMemberId()).isEqualTo(a.getMemberId());
            assertThat(event.getEventId()).isEqualTo(eventId);
        });
    }

    @Test
    void 연속으로_두_번_실패하면_이번_회차를_끝낸다() {
        Member a = interested(null);
        Member b = interested(null);
        interested(null);
        stockChangeService.checkAndNotify(productStoreId);
        failFor(a, b);

        publisher.publish();

        assertThat(published).isEmpty();
        assertThat(rows()).isEqualTo(3);
    }

    @Test
    void 내용을_만들지_못하는_줄이_앞에_둘_있어도_뒤의_알림은_나간다() {
        Member a = interested(null);
        Member b = interested(null);
        Member c = interested(null);
        stockChangeService.checkAndNotify(productStoreId);
        NotificationSettingService broken = mock(NotificationSettingService.class, delegatesTo(settingService));
        doThrow(new IllegalStateException("설정을 읽지 못함")).when(broken).getActiveChannels(a.getMemberId());
        doThrow(new IllegalStateException("설정을 읽지 못함")).when(broken).getActiveChannels(b.getMemberId());

        new NotificationOutboxPublisher(outboxRepository, broken, producer).publish();

        assertThat(published).extracting(NotificationEvent::getMemberId).containsExactly(c.getMemberId());
        assertThat(rows()).isEqualTo(2);
    }

    @Test
    void 발행하는_사이_새_변화가_줄을_바꿔도_새_알림은_지워지지_않는다() {
        interested(null);
        stockChangeService.checkAndNotify(productStoreId);
        willAnswer(call -> {
            published.add(call.getArgument(0));
            if (published.size() == 1) {
                collected(0, 900_000);
            }
            return null;
        }).given(producer).sendNotification(any());

        publisher.publish();

        assertThat(publishedStatuses()).containsExactly("재고 있음", "재고 없음");
        assertThat(rows()).isZero();
    }

    @Test
    void 바꾸려던_줄을_발행기가_먼저_지웠어도_새_알림을_저장한다() {
        interested(null);
        stockChangeService.checkAndNotify(productStoreId);

        tx.executeWithoutResult(status -> {
            // 이 트랜잭션은 전 줄이 있다고 본다 (REPEATABLE READ). 그사이 발행기가 지운다
            assertThat(outboxRepository.count()).isEqualTo(1);
            CompletableFuture.runAsync(publisher::publish).join();
            outboxService.onStockChanged(new StockChangedEvent(productStoreId, 0));
        });

        assertThat(jdbc.queryForList("SELECT availability FROM notification_outbox", Integer.class)).containsExactly(0);
    }

    @Test
    void 알림을_저장하는_사이_관심_제품을_지워도_둘_다_실패하지_않는다() {
        Member a = interested(null);
        Member b = interested(null);
        stockChangeService.checkAndNotify(productStoreId);
        List<CompletableFuture<Void>> removal = new ArrayList<>();
        NotificationOutboxRepository slow = mock(NotificationOutboxRepository.class, delegatesTo(outboxRepository));
        // 전 줄을 지운 뒤 새 줄을 넣기 전에 회원이 관심 제품을 지운다. 잠그는 순서가 다르면 여기서 데드락이 난다
        willAnswer(call -> {
            outboxRepository.deleteByIds(call.getArgument(0));
            removal.add(removeInterest(a));
            assertThatThrownBy(() -> removal.get(0).get(500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return null;
        }).given(slow).deleteByIds(any());

        tx.executeWithoutResult(status -> new NotificationOutboxService(slow, interestProductRepository)
                .onStockChanged(new StockChangedEvent(productStoreId, 0)));

        removal.get(0).join();
        assertThat(pendingMembers()).containsExactly(b.getMemberCode());
    }

    @Test
    void 관심_제품을_지우는_중이면_기다렸다가_남은_회원의_알림만_저장한다() {
        Member a = interested(null);
        Member b = interested(null);

        CompletableFuture<Void> stockChange = tx.execute(status -> {
            interestProductService.deleteInterestProduct(productStoreId, a.getMemberId());
            em.flush();
            CompletableFuture<Void> change = CompletableFuture.runAsync(() -> stockChangeService.checkAndNotify(productStoreId));
            assertThatThrownBy(() -> change.get(500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return change;
        });

        stockChange.join();
        assertThat(pendingMembers()).containsExactly(b.getMemberCode());
    }

    private CompletableFuture<Void> removeInterest(Member member) {
        return CompletableFuture.runAsync(() -> interestProductService.deleteInterestProduct(productStoreId, member.getMemberId()));
    }

    private List<Long> pendingMembers() {
        return jdbc.queryForList("SELECT i.member_code FROM notification_outbox o JOIN interest_products i ON i.id = o.interest_product_id",
                Long.class);
    }

    @Test
    void 트랜잭션_없이는_저장할_수_없다() {
        InterestProduct interest = interestProductRepository.findById(tx.execute(status -> {
            interested(null);
            return interestProductRepository.findForUpdateByProductStoreId(productStoreId).get(0).getId();
        })).orElseThrow();

        assertThatThrownBy(() -> outboxService.saveTargetPrice(interest))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
    }
}
