package org.example.stockradar.feature.notification.service;

import jakarta.persistence.EntityManagerFactory;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.notification.dto.InterestProductResponseDto;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.product.entity.Category;
import org.example.stockradar.feature.product.entity.Product;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.entity.StockHistory;
import org.example.stockradar.feature.product.entity.Store;
import org.example.stockradar.feature.product.service.StockTimelineService;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 내 상품 목록의 판매처 이름과 재고 띠, 쿼리 수를 실제 MySQL에서 확인한다 (#263, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.properties.hibernate.generate_statistics=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({InterestProductService.class, StockTimelineService.class, NotificationOutboxService.class})
class InterestListTest {

    private static final String MEMBER = "a@test.com";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired InterestProductService service;
    @Autowired TestEntityManager em;
    @Autowired EntityManagerFactory emf;

    private final LocalDateTime now = LocalDateTime.now().withNano(0);
    private Member member;

    @BeforeEach
    void setUp() {
        member = em.persist(new Member(MEMBER, "pw", "A", null, Role.MEMBER));
    }

    /** 분류와 판매처가 상품마다 다르다. recordedDaysAgo일 전부터 재고가 있다 (null이면 기록 없음) */
    private void track(int no, Integer recordedDaysAgo) {
        Store store = em.persist(Store.builder().name("예시몰 " + no).build());
        Category category = em.persist(Category.builder().categoryName("분류 " + no).build());
        Product product = em.persist(Product.builder().productName("RTX 5070 " + no).modelName("m" + no).category(category).build());
        ProductStore ps = em.persist(ProductStore.builder().product(product).store(store).productUrl("https://x/" + no)
                .availability(1).currentPrice(900_000L).lastUpdated(now).build());
        if (recordedDaysAgo != null) {
            em.persist(StockHistory.builder().productStore(ps).availability(1).recordedAt(now.minusDays(recordedDaysAgo)).build());
        }
        em.persist(InterestProduct.builder().member(member).productStore(ps).targetPrice(800_000L).build());
    }

    private List<InterestProductResponseDto> list() {
        em.flush();
        em.clear();
        return service.getInterestProductsByMemberId(MEMBER, PageRequest.of(0, 10, Sort.by("createdAt").descending())).getContent();
    }

    @Test
    void 판매처_이름과_14일_재고_띠를_함께_준다() {
        track(1, 3);
        InterestProductResponseDto item = list().get(0);

        assertThat(item.getStoreName()).isEqualTo("예시몰 1");
        assertThat(item.getCategory()).isEqualTo("분류 1");
        assertThat(item.getTargetPrice()).isEqualTo(800_000L);
        assertThat(item.getDailyStock()).hasSize(14).startsWith((Integer) null).endsWith(100, 100, 100);
    }

    @Test
    void 상품이_늘어도_쿼리_수가_같다() {
        Statistics statistics = emf.unwrap(SessionFactory.class).getStatistics();
        track(1, 3);
        track(2, null);
        em.flush();
        statistics.clear();
        assertThat(list()).hasSize(2);
        long before = statistics.getPrepareStatementCount();

        for (int i = 3; i < 10; i++) {
            track(i, i % 2 == 0 ? null : i);
        }
        em.flush();
        statistics.clear();
        assertThat(list()).hasSize(9).allSatisfy(item -> assertThat(item.getDailyStock()).hasSize(14));
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(before);
    }
}
