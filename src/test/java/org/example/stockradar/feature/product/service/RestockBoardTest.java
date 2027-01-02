package org.example.stockradar.feature.product.service;

import org.example.stockradar.feature.product.dto.ModelCardDto;
import org.example.stockradar.feature.product.dto.ProductModelDto;
import org.example.stockradar.feature.product.dto.RestockBoardDto;
import org.example.stockradar.feature.product.dto.ProductItemDto;
import org.example.stockradar.feature.product.dto.StockChange;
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
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** 홈의 재입고·모델별 재고를 실제 MySQL로 확인한다 (#235, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ProductQueryService.class, StockTimelineService.class, PriceTimelineService.class})
class RestockBoardTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired TestEntityManager em;
    @Autowired ProductQueryService service;
    @Autowired StockTimelineService timeline;

    private final LocalDateTime now = LocalDateTime.now().withNano(0);
    private Store store;

    @BeforeEach
    void setUp() {
        store = em.persist(Store.builder().name("예시몰 A").build());
    }

    private Long product(String name, String url, long price, LocalDateTime lastUpdated, int availability) {
        Product product = em.persist(Product.builder().productName(name).modelName(name + url).build());
        return em.persist(ProductStore.builder().product(product).store(store).productUrl(url)
                .availability(availability).currentPrice(price).lastUpdated(lastUpdated).build()).getProductStoreId();
    }

    /** 오래된 것부터 daysAgo일 전에 재고가 바뀐 제품. 마지막 값이 지금 재고다 */
    private Long product(String name, String url, long price, int[] availabilities, int[] daysAgo) {
        Long id = product(name, url, price, now, availabilities[availabilities.length - 1]);
        ProductStore ps = em.find(ProductStore.class, id);
        for (int i = 0; i < daysAgo.length; i++) {
            em.persist(StockHistory.builder().productStore(ps).availability(availabilities[i]).recordedAt(now.minusDays(daysAgo[i])).build());
        }
        return id;
    }

    private static int[] of(int... values) {
        return values;
    }

    private RestockBoardDto board() {
        em.flush();
        em.clear();
        return service.findRestocks();
    }

    @Test
    void 다시_들어온_제품을_최근_것부터_제품마다_하나씩_준다() {
        Long twice = product("지포스 RTX 5070 A", "https://x/1", 900_000, of(0, 1, 0, 1), of(40, 9, 5, 3));
        Long soldOutAgain = product("지포스 RTX 5060 B", "https://x/2", 450_000, of(1, 0, 1, 0), of(60, 20, 2, 1));
        product("지포스 RTX 5060 처음 수집", "https://x/3", 450_000, of(1), of(1));
        product("지포스 RTX 5060 오래전 재입고", "https://x/4", 450_000, of(0, 1), of(40, 20));
        product("지포스 RTX 5060 체험", "https://x/about?item=rtx5060-fast", 450_000, of(0, 1), of(2, 1));
        product("지포스 RTX 4060 추적하지 않는 모델", "https://x/5", 400_000, of(0, 1), of(2, 1));

        RestockBoardDto board = board();

        assertThat(board.restocks()).extracting(item -> item.product().productStoreId()).containsExactly(soldOutAgain, twice);
        assertThat(board.restocks()).extracting(ProductItemDto::restockedAt).containsExactly(now.minusDays(2), now.minusDays(3));
        assertThat(board.restocks()).extracting(item -> item.product().availability()).containsExactly(0, 1);
        assertThat(board.restocks()).allSatisfy(item -> assertThat(item.dailyStock()).hasSize(14).doesNotContainNull());
        assertThat(board.restocks().get(0).dailyStock().subList(0, 11)).containsOnly(0);
        // 재입고가 있어도 지금 살 수 있는 제품을 함께 준다 (#247)
        assertThat(board.available()).extracting(item -> item.product().productStoreId()).first().isEqualTo(twice);
        assertThat(board.available()).hasSize(2);
    }

    @Test
    void 지금_살_수_있는_제품은_모델마다_가장_싼_것_하나씩_최근에_들어온_순서다() {
        product("지포스 RTX 5070 비쌈", "https://x/1", 950_000, of(0, 1), of(20, 1));
        Long cheap5070 = product("지포스 RTX 5070 쌈", "https://x/2", 900_000, of(0, 1), of(20, 5));
        Long never = product("지포스 RTX 3050 계속 있음", "https://x/3", 250_000, of(1), of(40));
        Long cheap5060 = product("지포스 RTX 5060 쌈", "https://x/4", 450_000, of(0, 1), of(20, 2));
        product("지포스 RTX 5060 비쌈", "https://x/5", 470_000, of(1), of(40));
        product("지포스 RTX 5060 체험", "https://x/about?item=rtx5060-fast", 400_000, of(0, 1), of(2, 1));
        product("지포스 RTX 5060 Ti 품절", "https://x/6", 600_000, of(1, 0), of(20, 1));

        assertThat(board().available()).extracting(item -> item.product().productStoreId())
                .containsExactly(cheap5060, cheap5070, never);
    }

    @Test
    void 열_개까지만_준다() {
        IntStream.range(0, 12).forEach(i -> product("지포스 RTX 5070 " + i, "https://x/" + i, 900_000, of(0, 1), of(20, i + 1)));

        assertThat(board().restocks()).hasSize(10).first()
                .satisfies(item -> assertThat(item.product().productName()).isEqualTo("지포스 RTX 5070 0"));
    }

    @Test
    void 재입고가_없으면_지금_살_수_있는_제품을_싼_것부터_준다() {
        Long expensive = product("지포스 RTX 5070 A", "https://x/1", 900_000, of(1), of(1));
        Long cheap = product("지포스 RTX 5060 B", "https://x/2", 450_000, of(1), of(30));
        product("지포스 RTX 5060 품절", "https://x/3", 400_000, of(1, 0), of(30, 2));
        product("지포스 RTX 5060 오래 확인 안 됨", "https://x/4", 400_000, now.minusHours(3), 1);

        RestockBoardDto board = board();

        assertThat(board.restocks()).isEmpty();
        assertThat(board.available()).extracting(item -> item.product().productStoreId()).containsExactly(cheap, expensive);
        assertThat(board.available()).allSatisfy(item -> assertThat(item.restockedAt()).isNull());
        assertThat(board.available().get(0).dailyStock()).containsOnly(100);
        assertThat(board.available().get(1).dailyStock().subList(0, 12)).containsOnlyNulls();
    }

    @Test
    void 기간_앞의_기록은_제품마다_직전_하나만_읽는다() {
        Long id = product("지포스 RTX 5070 A", "https://x/1", 900_000, of(1, 0, 1, 0, 1), of(90, 80, 70, 60, 1));
        Long other = product("지포스 RTX 5070 B", "https://x/2", 900_000, of(1, 0), of(50, 40));
        em.flush();

        var changes = timeline.findChanges(List.of(id, other), now);

        assertThat(changes.get(id)).containsExactly(
                new StockChange(id, 0, now.minusDays(60)), new StockChange(id, 1, now.minusDays(1)));
        assertThat(changes.get(other)).containsExactly(new StockChange(other, 0, now.minusDays(40)));
    }

    @Test
    void 이력이_지워진_제품은_지금_재고가_기간_내내_이어진_것으로_본다() {
        product("지포스 RTX 5070 A", "https://x/1", 900_000, now, 1);

        assertThat(board().available().get(0).dailyStock()).hasSize(14).containsOnly(100);
    }

    @Test
    void 모델마다_제품_수와_지금_재고가_있는_제품_수와_최저가를_준다() {
        product("지포스 RTX 5060 A", "https://x/1", 460_000, now, 1);
        product("지포스 RTX 5060 B", "https://x/2", 450_000, now, 1);
        product("지포스 RTX 5060 품절", "https://x/3", 400_000, now, 0);
        product("지포스 RTX 5060 오래 확인 안 됨", "https://x/4", 390_000, now.minusHours(3), 1);
        product("지포스 RTX 5060 Ti 다른 모델", "https://x/5", 640_000, now, 1);
        product("지포스 RTX 5060 체험", "https://x/about?item=rtx5060-fast", 380_000, now, 1);
        product("지포스 RTX 3050 품절", "https://x/6", 230_000, now, 0);
        product("지포스 RTX 5050 체험", "https://x/about?item=rtx5050-fast", 300_000, now, 1);
        em.flush();

        List<ProductModelDto> models = service.findModels();
        assertThat(models).extracting(ProductModelDto::slug).containsExactly("rtx5090", "rtx5080", "rtx5070ti", "rtx5070",
                "rtx5060ti", "rtx5060", "rtx5050", "rtx3050", "rx9070xt", "rx9070", "rx9060xt", "rx7600");
        assertThat(models).filteredOn(m -> m.inStockCount() > 0).containsExactly(
                new ProductModelDto("rtx5060ti", "RTX 5060 Ti", 1, 1, 640_000L),
                new ProductModelDto("rtx5060", "RTX 5060", 4, 2, 450_000L));
        assertThat(models).filteredOn(m -> m.inStockCount() == 0).hasSize(10).allMatch(m -> m.lowestPrice() == null);
        // 모두 품절인 모델과 제품이 하나도 없는 모델을 구분한다. 체험 제품은 세지 않는다 (#433)
        assertThat(models).contains(new ProductModelDto("rtx3050", "RTX 3050", 1, 0, null),
                new ProductModelDto("rtx5050", "RTX 5050", 0, 0, null), new ProductModelDto("rx9070", "RX 9070", 0, 0, null));
    }

    @Test
    void 카드마다_용량을_나눠_제품_수와_재고_수와_최저가를_준다() {
        product("지포스 RTX 5060 Ti 듀얼 8GB", "https://x/1", 620_000, now, 1);
        product("지포스 RTX 5060 Ti 트리플 16GB", "https://x/2", 720_000, now, 1);
        product("지포스 RTX 5060 Ti 듀얼 16GB", "https://x/3", 700_000, now, 1);
        product("지포스 RTX 5060 Ti 용량 모름", "https://x/4", 500_000, now, 1);
        product("지포스 RTX 5060 Ti 16GB 오래 확인 안 됨", "https://x/5", 510_000, now.minusHours(3), 1);
        product("지포스 RTX 5060 Ti 16GB 체험", "https://x/about?item=rtx5060ti-fast", 520_000, now, 1);
        product("지포스 RTX 3050 6GB 품절", "https://x/6", 230_000, now, 0);
        product("지포스 RTX 5070 이름에 용량 없음", "https://x/7", 900_000, now, 1);
        em.flush();

        List<ModelCardDto> cards = service.findCards();
        assertThat(cards).extracting(ModelCardDto::name).containsExactly("RTX 5090", "RTX 5080", "RTX 5070 Ti", "RTX 5070",
                "RTX 5060 Ti 8GB", "RTX 5060 Ti 16GB", "RTX 5060", "RTX 5050", "RTX 3050 6GB", "RTX 3050 8GB",
                "RX 9070 XT", "RX 9070", "RX 9060 XT 8GB", "RX 9060 XT 16GB", "RX 7600");
        assertThat(cards).filteredOn(c -> c.inStockCount() > 0).containsExactly(
                new ModelCardDto("rtx5070", "RTX 5070", 12, 250, 650, 1, 1, 900_000L),
                new ModelCardDto("rtx5060ti", "RTX 5060 Ti 8GB", 8, 180, 600, 1, 1, 620_000L),
                new ModelCardDto("rtx5060ti", "RTX 5060 Ti 16GB", 16, 180, 600, 3, 2, 700_000L));
        // 품절인 카드와, 같은 모델의 다른 용량만 있어 제품이 없는 카드 (#433)
        assertThat(cards).contains(new ModelCardDto("rtx3050", "RTX 3050 6GB", 6, 70, 300, 1, 0, null),
                new ModelCardDto("rtx3050", "RTX 3050 8GB", 8, 130, 550, 0, 0, null));
    }
}
