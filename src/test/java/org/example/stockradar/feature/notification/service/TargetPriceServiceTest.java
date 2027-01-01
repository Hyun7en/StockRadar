package org.example.stockradar.feature.notification.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.notification.dto.InterestProductRequestDto;
import org.example.stockradar.feature.notification.dto.TrackedProductDto;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.product.entity.*;
import org.example.stockradar.feature.product.service.StockTimelineService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

/** 목표가 설정과 알림 규칙을 실제 MySQL에서 확인한다 (#162, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TargetPriceService.class, InterestProductService.class, StockTimelineService.class})
class TargetPriceServiceTest {

    private static final String MEMBER = "a@test.com";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired TargetPriceService service;
    @Autowired InterestProductService interestProductService;
    @Autowired TestEntityManager em;
    @MockitoBean NotificationOutboxService outboxService;

    private Long id;
    private Long memberCode;

    /** 재고 있고 900,000원인 제품을 관심 등록한 상태 */
    @BeforeEach
    void setUp() {
        Category category = em.persist(Category.builder().categoryName("GPU").build());
        Store store = em.persist(Store.builder().name("컴퓨존").build());
        Product product = em.persist(Product.builder().productName("RTX 5070").modelName("RTX 5070").category(category).build());
        ProductStore ps = em.persist(ProductStore.builder().product(product).store(store).productUrl("https://x")
                .availability(1).currentPrice(900_000L).lastUpdated(LocalDateTime.now()).build());
        Member member = em.persist(new Member(MEMBER, "pw", "A", null, Role.MEMBER));
        em.persist(InterestProduct.builder().member(member).productStore(ps).build());
        id = ps.getProductStoreId();
        memberCode = member.getMemberCode();
    }

    /** 수집으로 가격·재고가 바뀐 뒤 확인한다 */
    private void collected(long price, int availability) {
        ProductStore ps = em.find(ProductStore.class, id);
        ps.applyCrawl(ps.getProduct(), ps.getStore(), availability, price, ps.getLastUpdated());
        em.flush();
        service.checkAndNotify(id);
        em.flush();
        em.clear();
    }

    private void lastCrawledAt(LocalDateTime at) {
        ProductStore ps = em.find(ProductStore.class, id);
        ps.applyCrawl(ps.getProduct(), ps.getStore(), ps.getAvailability(), null, at);
    }

    private void verifySent(int times) {
        verify(outboxService, times(times)).saveTargetPrice(any());
    }

    @Test
    void 목표가_이하가_되면_한_번만_알린다() {
        interestProductService.changeTargetPrice(id, MEMBER, 850_000L);

        collected(850_001, 1);
        verifySent(0);
        collected(850_000, 1);
        collected(840_000, 1);

        verifySent(1);
        verify(outboxService).saveTargetPrice(argThat(interest -> interest.getMember().getMemberCode().equals(memberCode)
                && interest.getProductStore().getProductStoreId().equals(id)));
    }

    @Test
    void 목표가보다_올랐다가_내려오거나_목표가를_바꾸면_다시_알린다() {
        interestProductService.changeTargetPrice(id, MEMBER, 850_000L);
        collected(840_000, 1);
        collected(900_000, 1);
        collected(840_000, 1);
        verifySent(2);

        interestProductService.changeTargetPrice(id, MEMBER, 800_000L);
        collected(790_000, 1);
        verifySent(3);
    }

    @Test
    void 품절이면_기다렸다가_재고가_들어오면_알린다() {
        interestProductService.changeTargetPrice(id, MEMBER, 850_000L);
        collected(840_000, 0);
        verifySent(0);

        collected(840_000, 1);
        verifySent(1);
    }

    @Test
    void 오래된_수집_결과는_알리지_않고_새로_수집되면_알린다() {
        interestProductService.changeTargetPrice(id, MEMBER, 850_000L);
        lastCrawledAt(LocalDateTime.now().minusMinutes(11));
        collected(840_000, 1);
        verifySent(0);

        lastCrawledAt(LocalDateTime.now());
        collected(840_000, 1);
        verifySent(1);
    }

    @Test
    void 목표가를_끄거나_정하지_않으면_알리지_않는다() {
        collected(100, 1);
        collected(900_000, 1);
        interestProductService.changeTargetPrice(id, MEMBER, 850_000L);
        interestProductService.changeTargetPrice(id, MEMBER, null);
        collected(100, 1);

        verifySent(0);
    }

    @Test
    void 재고가_있으면_지금_가격보다_낮아야_하고_품절이면_상관없다() {
        assertThatThrownBy(() -> interestProductService.changeTargetPrice(id, MEMBER, 900_000L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("900,000원");

        collected(900_000, 0);
        interestProductService.changeTargetPrice(id, MEMBER, 950_000L);
        assertThat(interestProductService.getInterestProductsByMemberId(MEMBER, org.springframework.data.domain.PageRequest.of(0, 10))
                .getContent().get(0).getTargetPrice()).isEqualTo(950_000L);
    }

    @Test
    void 다른_회원의_관심_제품은_바꿀_수_없다() {
        assertThatThrownBy(() -> interestProductService.changeTargetPrice(id, "other@test.com", 1L))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 등록하면서_목표가를_정하면_그_가격에_알린다() {
        Member other = em.persist(new Member("other@test.com", "pw", "B", null, Role.MEMBER));

        interestProductService.registerInterestProduct(new InterestProductRequestDto(id, 850_000L), other);
        em.flush();

        assertThat(interestProductService.getTrackedProducts("other@test.com")).containsExactly(new TrackedProductDto(id, 850_000L));
        collected(840_000, 1);
        verifySent(1);
    }

    @Test
    void 등록할_때_목표가가_지금_가격_이상이면_등록도_되지_않는다() {
        Member other = em.persist(new Member("other@test.com", "pw", "B", null, Role.MEMBER));

        assertThatThrownBy(() -> interestProductService.registerInterestProduct(new InterestProductRequestDto(id, 900_000L), other))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        em.flush();
        assertThat(interestProductService.getTrackedProducts("other@test.com")).isEmpty();
    }

    @Test
    void 이미_등록한_제품이면_목표가를_함께_보내도_바꾸지_않는다() {
        Member member = em.getEntityManager().createQuery("SELECT m FROM Member m WHERE m.memberId = :id", Member.class)
                .setParameter("id", MEMBER).getSingleResult();

        assertThatThrownBy(() -> interestProductService.registerInterestProduct(new InterestProductRequestDto(id, 850_000L), member))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_INTEREST_PRODUCT));
        assertThat(interestProductService.getTrackedProducts(MEMBER)).containsExactly(new TrackedProductDto(id, null));
    }
}
