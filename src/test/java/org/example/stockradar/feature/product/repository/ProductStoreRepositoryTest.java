package org.example.stockradar.feature.product.repository;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.product.entity.*;
import org.example.stockradar.feature.notification.dto.TrackedProductDto;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 실제 MySQL 8에서 Flyway V1 적용 → Hibernate validate → 쿼리 동작까지 확인한다.
 * (Docker 필요)
 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ProductStoreRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired TestEntityManager em;
    @Autowired ProductStoreRepository productStoreRepository;
    @Autowired PriceHistoryRepository priceHistoryRepository;
    @Autowired InterestProductRepository interestProductRepository;
    @Autowired MemberRepository memberRepository;

    private Product rtx4060ti;
    private ProductStore storeA;
    private ProductStore storeB;

    @BeforeEach
    void setUp() {
        Category gpu = em.persist(Category.builder().categoryName("GPU").build());
        Store a = em.persist(Store.builder().name("다나와").build());
        Store b = em.persist(Store.builder().name("컴퓨존").build());

        rtx4060ti = em.persist(Product.builder()
                .productName("갤럭시 RTX 4060 Ti EX 8GB").modelName("RTX 4060 Ti EX 8GB").category(gpu).build());
        Product rtx3050 = em.persist(Product.builder()
                .productName("MSI RTX 3050 벤투스 8GB").modelName("RTX 3050 VENTUS 8GB").category(gpu).build());

        // 같은 모델을 두 판매처가 판매
        storeA = em.persist(productStore(rtx4060ti, a, "https://a.example/4060ti", 1, 569_000L));
        storeB = em.persist(productStore(rtx4060ti, b, "https://b.example/4060ti", 0, 549_000L));
        em.persist(productStore(rtx3050, a, "https://a.example/3050", 1, 289_000L));
        em.flush();
        em.clear();
    }

    private static ProductStore productStore(Product product, Store store, String url, int availability, long price) {
        return ProductStore.builder()
                .product(product).store(store).productUrl(url)
                .availability(availability).currentPrice(price).lastUpdated(LocalDateTime.now())
                .build();
    }

    @Test
    void 한_제품에_판매처_N개가_붙는다() {
        List<ProductStore> all = productStoreRepository.findAll();

        assertThat(all).hasSize(3);
        assertThat(all).filteredOn(ps -> ps.getProduct().getProductId().equals(rtx4060ti.getProductId()))
                .extracting(ps -> ps.getStore().getName())
                .containsExactlyInAnyOrder("다나와", "컴퓨존");
    }

    @Test
    void 토큰_DTO_조회는_판매처별로_한_줄씩_나온다() {
        List<ProductResponseDto> dtos = productStoreRepository.findDtosByProductNameContaining("4060");

        assertThat(dtos).extracting(ProductResponseDto::getProductStoreId)
                .containsExactlyInAnyOrder(storeA.getProductStoreId(), storeB.getProductStoreId());
        assertThat(dtos).allSatisfy(dto -> assertThat(dto.getProductId()).isEqualTo(rtx4060ti.getProductId()));
        assertThat(dtos).extracting(ProductResponseDto::getPrice).containsExactlyInAnyOrder(569_000L, 549_000L);
    }

    @Test
    void 같은_URL은_두번_저장할_수_없다() {
        Product product = em.find(Product.class, rtx4060ti.getProductId());
        Store store = em.find(Store.class, storeA.getStore().getStoreId());

        assertThatThrownBy(() -> {
            productStoreRepository.saveAndFlush(productStore(product, store, "https://a.example/4060ti", 1, 1L));
        }).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 관심_제품은_판매처_단위이고_회원당_한번만_등록된다() {
        Member member = memberRepository.save(new Member("u@test.com", "pw", "유저", null, Role.MEMBER));
        ProductStore ps = em.find(ProductStore.class, storeA.getProductStoreId());
        interestProductRepository.saveAndFlush(InterestProduct.builder().member(member).productStore(ps).build());

        assertThat(interestProductRepository.findWithMemberByProductStoreId(ps.getProductStoreId())).hasSize(1);
        assertThat(interestProductRepository.findWithMemberByProductStoreId(storeB.getProductStoreId())).isEmpty();
        assertThatThrownBy(() -> interestProductRepository.saveAndFlush(
                InterestProduct.builder().member(member).productStore(ps).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 알림_받는_제품은_내_것만_목표가와_함께_준다() {
        Member me = memberRepository.save(new Member("me@test.com", "pw", "나", null, Role.MEMBER));
        Member other = memberRepository.save(new Member("other@test.com", "pw", "남", null, Role.MEMBER));
        ProductStore a = em.find(ProductStore.class, storeA.getProductStoreId());
        ProductStore b = em.find(ProductStore.class, storeB.getProductStoreId());
        interestProductRepository.save(InterestProduct.builder().member(me).productStore(a).build());
        interestProductRepository.save(InterestProduct.builder().member(me).productStore(b).targetPrice(500_000L).build());
        interestProductRepository.saveAndFlush(InterestProduct.builder().member(other).productStore(a).targetPrice(1L).build());

        assertThat(interestProductRepository.findTrackedProducts("me@test.com")).containsExactlyInAnyOrder(
                new TrackedProductDto(a.getProductStoreId(), null), new TrackedProductDto(b.getProductStoreId(), 500_000L));
    }

    @Test
    void 닉네임은_대소문자만_달라도_같은_것으로_본다() {
        memberRepository.saveAndFlush(new Member("n1@test.com", "pw", "Radar레이더", null, Role.MEMBER));

        assertThat(memberRepository.existsByNickname("rADAR레이더")).isTrue();
        assertThat(memberRepository.existsByNickname("Radar레이다")).isFalse();
        assertThatThrownBy(() -> memberRepository.saveAndFlush(new Member("n2@test.com", "pw", "radar레이더", null, Role.MEMBER)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 스케줄러용_관심_제품_조회는_회원을_함께_가져온다() {
        Member member = memberRepository.save(new Member("u2@test.com", "pw", "유저", null, Role.MEMBER));
        ProductStore ps = em.find(ProductStore.class, storeA.getProductStoreId());
        interestProductRepository.saveAndFlush(InterestProduct.builder().member(member).productStore(ps).build());
        em.clear();

        List<InterestProduct> found = interestProductRepository.findWithMemberByProductStoreId(ps.getProductStoreId());

        assertThat(found).hasSize(1);
        // 영속성 컨텍스트 밖에서도 읽을 수 있도록 프록시가 아닌 초기화된 엔티티여야 함
        assertThat(Hibernate.isInitialized(found.get(0).getMember())).isTrue();
        assertThat(found.get(0).getMember().getMemberId()).isEqualTo("u2@test.com");
    }

    @Test
    void 기준_시각_이전의_가격_이력만_삭제된다() {
        ProductStore ps = em.find(ProductStore.class, storeA.getProductStoreId());
        LocalDateTime now = LocalDateTime.now();
        priceHistoryRepository.save(PriceHistory.builder().productStore(ps).price(600_000L).recordedAt(now.minusDays(31)).build());
        priceHistoryRepository.save(PriceHistory.builder().productStore(ps).price(569_000L).recordedAt(now.minusDays(1)).build());
        priceHistoryRepository.flush();

        int deleted = priceHistoryRepository.deleteRecordedBefore(now.minusDays(30));

        assertThat(deleted).isEqualTo(1);
        assertThat(priceHistoryRepository.findByProductStore_ProductStoreIdOrderByRecordedAtAsc(ps.getProductStoreId()))
                .extracting(PriceHistory::getPrice).containsExactly(569_000L);
    }

    @Test
    void 알린_재고와_현재_재고가_다른_제품만_재시도_대상이다() {
        productStoreRepository.findAll().forEach(ProductStore::startTracking);
        em.flush();
        assertThat(productStoreRepository.findIdsWithStockChange()).isEmpty();

        ProductStore soldOut = em.find(ProductStore.class, storeA.getProductStoreId());
        soldOut.applyCrawl(soldOut.getProduct(), soldOut.getStore(), 0, null, LocalDateTime.now());
        ProductStore neverChecked = em.persist(productStore(soldOut.getProduct(), soldOut.getStore(), "https://a.example/new", 1, 579_000L));
        em.flush();

        assertThat(productStoreRepository.findIdsWithStockChange())
                .containsExactlyInAnyOrder(soldOut.getProductStoreId(), neverChecked.getProductStoreId());
    }
}
