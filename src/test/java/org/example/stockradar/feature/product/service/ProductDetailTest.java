package org.example.stockradar.feature.product.service;

import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.PriceChange;
import org.example.stockradar.feature.product.dto.ProductDetailDto;
import org.example.stockradar.feature.product.dto.ProductHistoryDto;
import org.example.stockradar.feature.product.dto.ProductHistoryDto.PricePoint;
import org.example.stockradar.feature.product.dto.ProductHistoryDto.StockPoint;
import org.example.stockradar.feature.product.dto.ProductItemDto;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.entity.PriceHistory;
import org.example.stockradar.feature.product.entity.Product;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.entity.StockHistory;
import org.example.stockradar.feature.product.entity.Store;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 제품 목록과 상세에 쓰는 조회를 실제 MySQL로 확인한다 (#249, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ProductQueryService.class, StockTimelineService.class, PriceTimelineService.class})
class ProductDetailTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired TestEntityManager em;
    @Autowired ProductQueryService service;

    private final LocalDateTime now = LocalDateTime.now().withNano(0);
    private Store store;

    @BeforeEach
    void setUp() {
        store = em.persist(Store.builder().name("예시몰 A").build());
    }

    private ProductStore product(String name, String url, Long price, int availability) {
        return sell(em.persist(Product.builder().productName(name).modelName(name + url).build()), store, url, price, availability);
    }

    private ProductStore sell(Product product, Store store, String url, Long price, int availability) {
        return em.persist(ProductStore.builder().product(product).store(store).productUrl(url)
                .availability(availability).currentPrice(price).lastUpdated(now).build());
    }

    /** 오래된 것부터 daysAgo일 전에 가격이 바뀐 제품. 마지막 값이 지금 가격이다 */
    private Long priced(String name, int availability, long[] prices, int... daysAgo) {
        ProductStore ps = product(name, "https://x/" + name, prices[prices.length - 1], availability);
        for (int i = 0; i < daysAgo.length; i++) {
            price(ps, prices[i], now.minusDays(daysAgo[i]));
        }
        return ps.getProductStoreId();
    }

    private static long[] of(long... prices) {
        return prices;
    }

    private void price(ProductStore ps, long price, LocalDateTime at) {
        em.persist(PriceHistory.builder().productStore(ps).price(price).recordedAt(at).build());
    }

    private void stock(ProductStore ps, int availability, LocalDateTime at) {
        em.persist(StockHistory.builder().productStore(ps).availability(availability).recordedAt(at).build());
    }

    @Test
    void 이력은_기간_앞의_마지막_값에서_시작해_바뀐_시점을_오래된_순으로_준다() {
        ProductStore ps = product("지포스 RTX 5070 A", "https://x/1", 700_000L, 1);
        price(ps, 950_000, now.minusDays(200));
        price(ps, 900_000, now.minusDays(100));
        price(ps, 800_000, now.minusDays(40));
        price(ps, 750_000, now.minusDays(20));
        price(ps, 700_000, now.minusDays(5));
        stock(ps, 1, now.minusDays(200));
        stock(ps, 0, now.minusDays(60));
        stock(ps, 1, now.minusDays(5));
        ProductStore other = product("지포스 RTX 5070 B", "https://x/2", 1_000L, 0);
        price(other, 1_000, now.minusDays(10));
        stock(other, 0, now.minusDays(10));
        em.flush();
        em.clear();

        ProductHistoryDto month = service.findHistory(ps.getProductStoreId(), 30);
        assertThat(month.prices()).containsExactly(new PricePoint(month.from(), 800_000L),
                new PricePoint(now.minusDays(20), 750_000L), new PricePoint(now.minusDays(5), 700_000L));
        assertThat(month.stocks()).containsExactly(new StockPoint(month.from(), false), new StockPoint(now.minusDays(5), true));

        ProductHistoryDto year = service.findHistory(ps.getProductStoreId(), 365);
        assertThat(year.prices()).hasSize(5).first().isEqualTo(new PricePoint(now.minusDays(200), 950_000L));
        assertThat(year.stocks()).hasSize(3).first().isEqualTo(new StockPoint(now.minusDays(200), true));

        // 기간 안에 바뀐 적이 없으면 시작 값 하나만 준다
        ProductHistoryDto recent = service.findHistory(ps.getProductStoreId(), 2);
        assertThat(recent.prices()).containsExactly(new PricePoint(recent.from(), 700_000L));
        assertThat(recent.stocks()).containsExactly(new StockPoint(recent.from(), true));

        // 1년 넘게 그대로라 이력이 지워졌으면 지금 값이 이어진 것으로 본다
        ProductStore unchanged = product("지포스 RTX 5070 C", "https://x/3", 600_000L, 1);
        em.flush();
        ProductHistoryDto flat = service.findHistory(unchanged.getProductStoreId(), 30);
        assertThat(flat.prices()).containsExactly(new PricePoint(flat.from(), 600_000L));
        assertThat(flat.stocks()).containsExactly(new StockPoint(flat.from(), true));
    }

    @Test
    void 최근_90일_중_가장_싸고_지금_살_수_있을_때만_최저가로_표시한다() {
        Long dropped = priced("RTX 5070 내려감", 1, of(900_000, 840_000), 100, 10);
        Long backToLowest = priced("RTX 5070 최저가로 돌아옴", 1, of(850_000, 900_000, 850_000), 100, 50, 10);
        Long lowerBefore = priced("RTX 5070 90일보다 전에 더 쌌음", 1, of(700_000, 900_000, 850_000), 200, 100, 10);
        priced("RTX 5070 기록이 짧음", 1, of(900_000, 850_000), 80, 10);
        priced("RTX 5070 내내 같은 가격", 1, of(850_000), 100);
        priced("RTX 5070 더 쌌던 적이 있음", 1, of(900_000, 800_000, 850_000), 100, 50, 10);
        priced("RTX 5070 지금 품절", 0, of(900_000, 850_000), 100, 10);
        product("RTX 5070 이력이 지워짐", "https://x/none", 850_000L, 1);
        ProductStore stale = em.find(ProductStore.class, priced("RTX 5070 확인 안 됨", 1, of(900_000, 850_000), 100, 10));
        stale.applyCrawl(stale.getProduct(), stale.getStore(), stale.getAvailability(), null, now.minusHours(3));
        // 품절이던 때에만 더 쌌어도 그래프에는 그 가격이 보인다
        ProductStore soldOutCheaper = em.find(ProductStore.class, priced("RTX 5070 품절 때 더 쌌음", 1, of(900_000, 800_000, 850_000), 100, 50, 10));
        stock(soldOutCheaper, 1, now.minusDays(100));
        stock(soldOutCheaper, 0, now.minusDays(51));
        stock(soldOutCheaper, 1, now.minusDays(9));
        em.flush();
        em.clear();

        assertThat(service.findByModel(TrackedModel.RTX_5070)).filteredOn(ProductItemDto::lowestIn90Days)
                .extracting(item -> item.product().getProductStoreId()).containsExactlyInAnyOrder(dropped, backToLowest, lowerBefore);
        // 홈도 같은 값을 준다. 가장 싼 제품은 최저가이고, 다시 들어온 제품은 품절 때 더 쌌다
        assertThat(service.findRestocks().available()).singleElement().satisfies(item -> {
            assertThat(item.product().getProductStoreId()).isEqualTo(dropped);
            assertThat(item.lowestIn90Days()).isTrue();
        });
        assertThat(service.findRestocks().restocks()).singleElement().satisfies(item -> assertThat(item.lowestIn90Days()).isFalse());
    }

    @Test
    void 지금_살_수_있는_제품의_30일_전_가격을_준다() {
        Long dropped = priced("RTX 5070 내려감", 1, of(900_000, 840_000), 100, 10);
        Long changedOften = priced("RTX 5070 30일 안에 여러 번 바뀜", 1, of(950_000, 900_000, 800_000, 870_000), 200, 40, 20, 10);
        Long startedLater = priced("RTX 5070 기록이 그 뒤에 시작", 1, of(900_000, 850_000), 29, 10);
        Long soldOut = priced("RTX 5070 지금 품절", 0, of(900_000, 850_000), 100, 10);
        Long erased = product("RTX 5070 이력이 지워짐", "https://x/none", 850_000L, 1).getProductStoreId();
        em.flush();
        em.clear();

        Map<Long, Long> monthAgo = new HashMap<>();
        service.findByModel(TrackedModel.RTX_5070).forEach(item -> monthAgo.put(item.product().getProductStoreId(), item.priceMonthAgo()));

        assertThat(monthAgo).containsEntry(dropped, 900_000L).containsEntry(changedOften, 900_000L)
                .containsEntry(startedLater, null).containsEntry(soldOut, null).containsEntry(erased, null).hasSize(5);
    }

    @Test
    void 정확히_30일_전에_바뀐_가격은_30일_전_가격이다() {
        LocalDateTime at = now.minusDays(30);
        PriceChange before = new PriceChange(1L, 900_000L, at.minusDays(1));

        assertThat(PriceTimelineService.priceAt(at, List.of(before, new PriceChange(1L, 850_000L, at)))).isEqualTo(850_000L);
        assertThat(PriceTimelineService.priceAt(at, List.of(before, new PriceChange(1L, 850_000L, at.plusSeconds(1))))).isEqualTo(900_000L);
        assertThat(PriceTimelineService.priceAt(at, List.of(new PriceChange(1L, 850_000L, at.plusSeconds(1))))).isNull();
    }

    @Test
    void 정확히_90일_전부터_기록이_있으면_알_수_있다() {
        LocalDateTime from = now.minusDays(90);
        PriceChange drop = new PriceChange(1L, 850_000L, now.minusDays(10));

        assertThat(PriceTimelineService.isLowest(850_000, List.of(new PriceChange(1L, 900_000L, from), drop), from)).isTrue();
        assertThat(PriceTimelineService.isLowest(850_000, List.of(new PriceChange(1L, 900_000L, from.plusSeconds(1)), drop), from)).isFalse();
    }

    @Test
    void 목록은_제품마다_14일_재고와_다시_들어온_시각을_준다() {
        ProductStore back = product("지포스 RTX 5070 A", "https://x/1", 900_000L, 1);
        stock(back, 0, now.minusDays(20));
        stock(back, 1, now.minusDays(3));
        ProductStore soldOut = product("지포스 RTX 5070 B", "https://x/2", 800_000L, 0);
        stock(soldOut, 0, now.minusDays(20));
        em.flush();
        em.clear();

        List<ProductItemDto> items = service.findByModel(TrackedModel.RTX_5070);

        assertThat(items).extracting(item -> item.product().getProductStoreId())
                .containsExactly(back.getProductStoreId(), soldOut.getProductStoreId());
        assertThat(items.get(0).restockedAt()).isEqualTo(now.minusDays(3));
        assertThat(items.get(0).dailyStock()).hasSize(14).endsWith(100, 100, 100).startsWith(0);
        assertThat(items.get(1).restockedAt()).isNull();
        assertThat(items.get(1).dailyStock()).hasSize(14).containsOnly(0);
    }

    @Test
    void 상세는_같은_모델의_다른_카드를_재고_있는_것부터_싼_순서로_세_개_준다() {
        Long id = product("지포스 RTX 5060 이 제품", "https://x/1", 400_000L, 1).getProductStoreId();
        Long soldOut = product("지포스 RTX 5060 품절", "https://x/2", 410_000L, 0).getProductStoreId();
        product("지포스 RTX 5060 품절 비쌈", "https://x/3", 490_000L, 0);
        Long expensive = product("지포스 RTX 5060 비쌈", "https://x/4", 480_000L, 1).getProductStoreId();
        Long cheap = product("지포스 RTX 5060 쌈", "https://x/5", 450_000L, 1).getProductStoreId();
        product("지포스 RTX 5060 Ti 다른 모델", "https://x/6", 440_000L, 1);
        product("지포스 RTX 5060 체험", "https://x/about?item=rtx5060-fast", 390_000L, 1);
        em.flush();
        em.clear();

        ProductDetailDto detail = service.findDetail(id);

        assertThat(detail.item().product().getProductName()).isEqualTo("지포스 RTX 5060 이 제품");
        assertThat(detail.item().product().getStoreName()).isEqualTo("예시몰 A");
        assertThat(detail.item().dailyStock()).hasSize(14);
        assertThat(detail.modelSlug()).isEqualTo("rtx5060");
        assertThat(detail.modelName()).isEqualTo("RTX 5060");
        assertThat(detail.others()).extracting(ProductResponseDto::getProductStoreId).containsExactly(cheap, expensive, soldOut);
        assertThat(detail.sellers()).isEmpty();
    }

    @Test
    void 상세는_같은_카드의_다른_판매처와_다른_카드를_나눠_준다() {
        Store b = em.persist(Store.builder().name("예시몰 B").build());
        Store c = em.persist(Store.builder().name("예시몰 C").build());
        ProductStore mine = product("지포스 RTX 5060 이 카드", "https://x/1", 400_000L, 1);
        Long soldOutSeller = sell(mine.getProduct(), b, "https://b/1", 390_000L, 0).getProductStoreId();
        Long seller = sell(mine.getProduct(), c, "https://c/1", 420_000L, 1).getProductStoreId();
        ProductStore other = product("지포스 RTX 5060 다른 카드", "https://x/2", 480_000L, 1);
        Long otherCheaper = sell(other.getProduct(), b, "https://b/2", 450_000L, 1).getProductStoreId();
        ProductStore trial = product("지포스 RTX 5060 체험", "https://x/about?item=rtx5060-fast", 380_000L, 1);
        em.flush();
        em.clear();

        ProductDetailDto detail = service.findDetail(mine.getProductStoreId());
        assertThat(detail.sellers()).extracting(ProductResponseDto::getProductStoreId).containsExactly(seller, soldOutSeller);
        assertThat(detail.others()).extracting(ProductResponseDto::getProductStoreId).containsExactly(otherCheaper);

        ProductDetailDto trialDetail = service.findDetail(trial.getProductStoreId());
        assertThat(trialDetail.sellers()).isEmpty();
        assertThat(trialDetail.others()).extracting(ProductResponseDto::getProductStoreId).containsExactly(mine.getProductStoreId(), otherCheaper);
    }

    @Test
    void 추적하지_않는_모델이면_모델과_다른_제품이_없고_없는_번호는_404() {
        Long id = product("지포스 RTX 4060", "https://x/1", 400_000L, 1).getProductStoreId();
        em.flush();

        ProductDetailDto detail = service.findDetail(id);
        assertThat(detail.modelSlug()).isNull();
        assertThat(detail.modelName()).isNull();
        assertThat(detail.others()).isEmpty();
        assertThatThrownBy(() -> service.findDetail(id + 1))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_NOT_FOUND));
    }
}
