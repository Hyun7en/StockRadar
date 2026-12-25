package org.example.stockradar.feature.product.service;

import org.example.stockradar.feature.product.dto.ModelPriceTrendDto;
import org.example.stockradar.feature.product.dto.PriceChange;
import org.example.stockradar.feature.product.dto.StockChange;
import org.example.stockradar.feature.product.entity.PriceHistory;
import org.example.stockradar.feature.product.entity.Product;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.entity.StockHistory;
import org.example.stockradar.feature.product.entity.Store;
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
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 모델별 30일 시세 (#247). 하루 최저가 계산은 순수 함수로, 조회는 실제 MySQL로 확인한다 (Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ModelPriceTrendService.class, StockTimelineService.class, PriceTimelineService.class})
class ModelPriceTrendServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    /** 12월 30일 낮 12시. 30일의 첫날은 12월 1일이라 12월 n일이 n-1번째다 */
    private static final LocalDateTime NOON = LocalDateTime.of(2026, 12, 30, 12, 0);

    @Autowired TestEntityManager em;
    @Autowired ModelPriceTrendService service;

    private final LocalDateTime now = LocalDateTime.now().withNano(0);
    private Store store;

    @BeforeEach
    void setUp() {
        store = em.persist(Store.builder().name("예시몰 A").build());
    }

    private static LocalDateTime dec(int day, int hour) {
        return LocalDateTime.of(2026, 12, day, hour, 0);
    }

    private static StockChange stock(int availability, LocalDateTime at) {
        return new StockChange(1L, availability, at);
    }

    private static PriceChange price(long price, LocalDateTime at) {
        return new PriceChange(1L, price, at);
    }

    private static List<Long> daily(List<StockChange> stocks, List<PriceChange> prices, LocalDateTime knownUntil, LocalDateTime now) {
        Long[] daily = new Long[ModelPriceTrendService.DAYS];
        ModelPriceTrendService.addLowest(daily, stocks, prices, knownUntil, now);
        return Arrays.asList(daily);
    }

    private static List<Long> daily(List<StockChange> stocks, List<PriceChange> prices) {
        return daily(stocks, prices, NOON, NOON);
    }

    @Test
    void 기간_전부터_같은_값이면_30일이_모두_같다() {
        LocalDateTime longAgo = NOON.minusDays(100);
        assertThat(daily(List.of(stock(1, longAgo)), List.of(price(900, longAgo)))).hasSize(30).containsOnly(900L);
    }

    @Test
    void 하루에_여러_번_바뀌면_재고가_있던_때의_가장_싼_값이다() {
        LocalDateTime longAgo = NOON.minusDays(100);
        // 10일: 900 → 700 → 800. 11일은 800
        List<Long> all = daily(List.of(stock(1, longAgo)),
                List.of(price(900, longAgo), price(700, dec(10, 9)), price(800, dec(10, 15))));
        assertThat(all.subList(8, 11)).containsExactly(900L, 700L, 800L);

        // 700이던 9~15시에 품절이었으면 그 값은 세지 않는다
        List<Long> soldOut = daily(List.of(stock(1, longAgo), stock(0, dec(10, 9)), stock(1, dec(10, 15))),
                List.of(price(900, longAgo), price(700, dec(10, 9)), price(800, dec(10, 15))));
        assertThat(soldOut.subList(8, 11)).containsExactly(900L, 800L, 800L);
    }

    @Test
    void 종일_품절이거나_기록_전이면_비어_있다() {
        List<Long> days = daily(List.of(stock(1, dec(5, 10)), stock(0, dec(6, 10)), stock(1, dec(8, 10))), List.of(price(900, dec(5, 10))));

        assertThat(days.subList(0, 4)).containsOnlyNulls();
        assertThat(days.subList(4, 8)).containsExactly(900L, 900L, null, 900L);
        assertThat(days.get(29)).isEqualTo(900L);
    }

    @Test
    void 자정에_바뀐_값은_앞날에_들어가지_않는다() {
        LocalDateTime longAgo = NOON.minusDays(100);
        List<Long> priceChanged = daily(List.of(stock(1, longAgo)), List.of(price(900, longAgo), price(700, dec(10, 0))));
        assertThat(priceChanged.subList(8, 10)).containsExactly(900L, 700L);

        List<Long> soldOut = daily(List.of(stock(1, longAgo), stock(0, dec(10, 0))), List.of(price(900, longAgo)));
        assertThat(soldOut.subList(8, 10)).containsExactly(900L, null);

        // 방금 자정이 지났어도 오늘 값이 있다
        assertThat(daily(List.of(stock(1, longAgo)), List.of(price(900, longAgo)), dec(30, 0), dec(30, 0)).get(29)).isEqualTo(900L);
    }

    @Test
    void 오래_확인되지_않은_상품은_마지막으로_확인한_날까지만_센다() {
        LocalDateTime longAgo = NOON.minusDays(100);
        List<Long> days = daily(List.of(stock(1, longAgo)), List.of(price(900, longAgo)), dec(20, 9), NOON);

        assertThat(days.subList(18, 21)).containsExactly(900L, 900L, null);
        assertThat(daily(List.of(stock(1, longAgo)), List.of(price(900, longAgo)), NOON.minusDays(50), NOON)).containsOnlyNulls();
    }

    private ProductStore product(String name, String url, long price, int availability, LocalDateTime lastUpdated) {
        Product product = em.persist(Product.builder().productName(name).modelName(name + url).build());
        return em.persist(ProductStore.builder().product(product).store(store).productUrl(url)
                .availability(availability).currentPrice(price).lastUpdated(lastUpdated).build());
    }

    private void recordPrice(ProductStore ps, long price, int daysAgo) {
        em.persist(PriceHistory.builder().productStore(ps).price(price).recordedAt(now.minusDays(daysAgo)).build());
    }

    private void recordStock(ProductStore ps, int availability, int daysAgo) {
        em.persist(StockHistory.builder().productStore(ps).availability(availability).recordedAt(now.minusDays(daysAgo)).build());
    }

    private List<ModelPriceTrendDto> trends(String slug) {
        em.flush();
        em.clear();
        return service.findTrends().stream().filter(t -> t.slug().equals(slug)).toList();
    }

    /** 용량으로 나누지 않은 모델 전체 */
    private ModelPriceTrendDto trend(String slug) {
        return trends(slug).stream().filter(t -> t.memoryGb() == null).findFirst().orElseThrow();
    }

    @Test
    void 용량이_둘인_모델은_용량마다_따로_더_주고_용량을_모르는_상품은_전체에만_넣는다() {
        product("지포스 RTX 5060 Ti A 8GB", "https://x/1", 620_000, 1, now);
        ProductStore gone16 = product("지포스 RTX 5060 Ti B 16GB", "https://x/2", 690_000, 0, now);
        recordPrice(gone16, 690_000, 60);
        recordStock(gone16, 1, 60);
        recordStock(gone16, 0, 10);
        product("지포스 RTX 5060 Ti C 16GB", "https://x/3", 720_000, 1, now);
        product("지포스 RTX 5060 Ti 용량 모름", "https://x/4", 600_000, 1, now);

        List<ModelPriceTrendDto> trends = trends("rtx5060ti");

        assertThat(trends).extracting(ModelPriceTrendDto::memoryGb).containsExactly(null, 8, 16);
        assertThat(trends).extracting(ModelPriceTrendDto::lowestPrice).containsExactly(600_000L, 620_000L, 690_000L);
        assertThat(trends).extracting(ModelPriceTrendDto::highestPrice).containsExactly(600_000L, 620_000L, 720_000L);
        assertThat(trends.get(0).dailyLowestPrices()).containsOnly(600_000L);
        assertThat(trends.get(1).dailyLowestPrices()).containsOnly(620_000L);
        assertThat(trends.get(2).dailyLowestPrices().subList(0, 19)).containsOnly(690_000L);
        assertThat(trends.get(2).dailyLowestPrices().subList(20, 30)).containsOnly(720_000L);
    }

    @Test
    void 용량이_하나인_모델은_전체_하나만_준다() {
        product("지포스 RTX 5070 A 12GB", "https://x/1", 950_000, 1, now);

        assertThat(trends("rtx5070")).extracting(ModelPriceTrendDto::memoryGb).containsExactly((Integer) null);
    }

    @Test
    void 그날_재고가_있던_상품_중_가장_싼_값을_모델마다_준다() {
        ProductStore cheapGone = product("지포스 RTX 5070 A", "https://x/1", 880_000, 0, now);
        recordPrice(cheapGone, 870_000, 90);
        recordPrice(cheapGone, 880_000, 60);
        recordStock(cheapGone, 1, 60);
        recordStock(cheapGone, 0, 10);
        ProductStore steady = product("지포스 RTX 5070 B", "https://x/2", 950_000, 1, now);
        recordPrice(steady, 950_000, 60);
        recordStock(steady, 1, 60);
        // 넣지 않는 것: 체험 상품, 다른 모델
        ProductStore trial = product("지포스 RTX 5070 체험", "https://x/about?item=rtx5070-fast", 100_000, 1, now);
        recordPrice(trial, 100_000, 60);
        recordStock(trial, 1, 60);
        product("지포스 RTX 5070 Ti", "https://x/3", 1_200_000, 1, now);

        ModelPriceTrendDto trend = trend("rtx5070");

        assertThat(trend.dailyLowestPrices()).hasSize(30);
        assertThat(trend.dailyLowestPrices().subList(0, 19)).containsOnly(880_000L);
        assertThat(trend.dailyLowestPrices().subList(20, 30)).containsOnly(950_000L);
        assertThat(trend.lowestPrice()).isEqualTo(880_000L);
        assertThat(trend.highestPrice()).isEqualTo(950_000L);
    }

    @Test
    void 이력이_지워진_상품은_지금_값이_기간_내내_이어진_것으로_본다() {
        product("지포스 RTX 5060 A", "https://x/1", 450_000, 1, now);

        assertThat(trend("rtx5060").dailyLowestPrices()).containsOnly(450_000L);
    }

    @Test
    void 싼_상품이_오늘_품절되면_최고가에_지금_최저가를_넣는다() {
        ProductStore soldOutNow = product("지포스 RTX 5060 A", "https://x/1", 450_000, 0, now);
        recordPrice(soldOutNow, 450_000, 60);
        recordStock(soldOutNow, 1, 60);
        em.persist(StockHistory.builder().productStore(soldOutNow).availability(0).recordedAt(now).build());
        product("지포스 RTX 5060 B", "https://x/2", 480_000, 1, now);

        ModelPriceTrendDto trend = trend("rtx5060");

        assertThat(trend.dailyLowestPrices()).containsOnly(450_000L);
        assertThat(trend.highestPrice()).isEqualTo(480_000L);
    }

    @Test
    void 재고가_한_번도_없던_모델은_최저가와_최고가도_비어_있다() {
        product("지포스 RTX 3050 A", "https://x/1", 250_000, 0, now);

        ModelPriceTrendDto trend = trend("rtx3050");

        assertThat(trend.dailyLowestPrices()).hasSize(30).containsOnlyNulls();
        assertThat(trend.lowestPrice()).isNull();
        assertThat(trend.highestPrice()).isNull();
    }
}
