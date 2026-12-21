package org.example.stockradar.feature.product.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.service.NotificationService;
import org.example.stockradar.feature.product.entity.*;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 수집 직후 알림과 재시도 스케줄러가 겹칠 때를 실제 MySQL 트랜잭션으로 확인한다 (#151, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(StockChangeService.class)
class StockChangeConcurrencyTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.0");

    @Autowired StockChangeService service;
    @Autowired ProductStoreRepository productStoreRepository;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;
    @MockitoBean NotificationService notificationService;

    private Long id;

    /** 품절로 알린 뒤 재고가 들어온 상품과 관심 회원 한 명 */
    @BeforeEach
    void setUp() {
        String key = String.valueOf(System.nanoTime());
        id = tx.execute(status -> {
            Category category = Category.builder().categoryName("GPU" + key).build();
            em.persist(category);
            Store store = Store.builder().name("컴퓨존" + key).build();
            em.persist(store);
            Product product = Product.builder().productName("RTX 5070").modelName(key).category(category).build();
            em.persist(product);
            ProductStore ps = ProductStore.builder().product(product).store(store).productUrl("https://x/" + key)
                    .availability(1).currentPrice(900_000L).lastUpdated(LocalDateTime.now()).lastNotifiedAvailability(0).build();
            em.persist(ps);
            Member member = new Member(key + "@test.com", "pw", key, null, Role.MEMBER);
            em.persist(member);
            em.persist(InterestProduct.builder().member(member).productStore(ps).build());
            return ps.getProductStoreId();
        });
    }

    private void whenNotified(Runnable action) {
        doAnswer(invocation -> {
            action.run();
            return null;
        }).when(notificationService).sendNotificationEvent(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void 동시에_확인해도_알림은_한_번만_간다() throws Exception {
        CountDownLatch sending = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        whenNotified(() -> {
            sending.countDown();
            await(release);
        });

        CompletableFuture<Boolean> first = CompletableFuture.supplyAsync(() -> service.checkAndNotify(id));
        assertThat(sending.await(10, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() -> service.checkAndNotify(id));
        Thread.sleep(500);  // 두 번째가 잠긴 행에서 기다리게 한다
        assertThat(second).isNotDone();
        release.countDown();

        assertThat(first.get(10, TimeUnit.SECONDS)).isTrue();
        assertThat(second.get(10, TimeUnit.SECONDS)).isFalse();
        verify(notificationService, times(1)).sendNotificationEvent(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void 발행이_실패하면_되돌려져_재시도_대상으로_남는다() {
        whenNotified(() -> {
            throw new IllegalStateException("broker down");
        });

        assertThatThrownBy(() -> service.checkAndNotify(id)).isInstanceOf(IllegalStateException.class);

        assertThat(productStoreRepository.findIdsWithStockChange()).contains(id);
    }

    @Test
    void 수집_저장은_그사이_바뀐_알림_상태를_덮어쓰지_않는다() {
        tx.executeWithoutResult(status -> {
            ProductStore ingesting = productStoreRepository.findById(id).orElseThrow();
            CompletableFuture.supplyAsync(() -> service.checkAndNotify(id)).join();
            ingesting.setCurrentPrice(890_000L);
        });

        ProductStore saved = productStoreRepository.findById(id).orElseThrow();
        assertThat(saved.getCurrentPrice()).isEqualTo(890_000L);
        assertThat(saved.getLastNotifiedAvailability()).isEqualTo(1);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
