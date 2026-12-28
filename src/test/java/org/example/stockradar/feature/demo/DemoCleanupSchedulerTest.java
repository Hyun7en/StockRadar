package org.example.stockradar.feature.demo;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.product.entity.Category;
import org.example.stockradar.feature.product.entity.Product;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.entity.Store;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 체험 서버의 자동 정리를 실제 MySQL에서 확인한다 (#195, #201, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "app.demo.enabled=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(DemoCleanupScheduler.class)
class DemoCleanupSchedulerTest {

    // crawlingServer/demo.py가 만드는 상품 주소와 같은 모양
    private static final String FAST = "https://demo.example.com/about?item=rtx3050-fast";
    private static final String REGULAR = "https://demo.example.com/about?item=rtx3050-0-a";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired DemoCleanupScheduler scheduler;
    @Autowired TestEntityManager em;
    @Autowired JdbcTemplate jdbc;

    private Store store;
    private Product product;
    private Member member;

    @BeforeEach
    void setUp() {
        store = em.persist(Store.builder().name("예시몰 A").build());
        Category category = em.persist(Category.builder().categoryName("GraphicsCard").build());
        product = em.persist(Product.builder().productName("[예시] 지포스").modelName("RTX 3050").category(category).build());
        member = em.persist(new Member("me@test.com", "", "나", null, Role.MEMBER));
    }

    /** 10분 전에 재고 상태(notified)를 알린 상품을 minutesAgo분 전에 등록했다 */
    private Long interest(String url, int notified, int minutesAgo) {
        ProductStore productStore = em.persist(ProductStore.builder().product(product).store(store).productUrl(url)
                .availability(notified).lastUpdated(LocalDateTime.now())
                .lastNotifiedAvailability(notified).lastNotifiedAt(LocalDateTime.now().minusMinutes(10)).build());
        Long id = em.persist(InterestProduct.builder().member(member).productStore(productStore).build()).getId();
        em.flush();
        jdbc.update("UPDATE interest_products SET created_at = ? WHERE id = ?", LocalDateTime.now().minusMinutes(minutesAgo), id);
        return id;
    }

    private List<Long> remaining() {
        return jdbc.queryForList("SELECT id FROM interest_products ORDER BY id", Long.class);
    }

    @Test
    void 체험_상품은_재입고_알림을_보낸_등록만_해제한다() {
        interest(FAST, 1, 11);
        Long afterAlert = interest(FAST.replace("3050", "5060"), 1, 9);
        Long soldOutAlertOnly = interest(FAST.replace("3050", "5070"), 0, 11);
        Long regular = interest(REGULAR, 1, 11);

        scheduler.releaseTrialInterests();

        assertThat(remaining()).containsExactly(afterAlert, soldOutAlertOnly, regular);
    }

    @Test
    void 재입고_알림을_아직_발행하지_않았으면_해제하지_않는다() {
        Long id = interest(FAST, 1, 11);
        jdbc.update("INSERT INTO notification_outbox (event_id, interest_product_id, type, availability, created_at) VALUES ('e', ?, 'STOCK_CHANGE', 1, NOW(6))", id);

        scheduler.releaseTrialInterests();
        assertThat(remaining()).containsExactly(id);

        jdbc.update("DELETE FROM notification_outbox");
        scheduler.releaseTrialInterests();
        assertThat(remaining()).isEmpty();
    }

    @Test
    void 설정을_켜지_않으면_정리하지_않는다() {
        new ApplicationContextRunner().withUserConfiguration(DemoCleanupScheduler.class)
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(DemoCleanupScheduler.class));
    }
}
