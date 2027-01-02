package org.example.stockradar.feature.crawl.service;

import org.example.stockradar.feature.crawl.dto.CrawlResultMessage;
import org.example.stockradar.feature.crawl.dto.CrawlSnapshotMessage;
import org.example.stockradar.feature.product.dto.PriceChange;
import org.example.stockradar.feature.product.dto.StockChange;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.*;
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

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 실제 MySQL 8 + Flyway 스키마에서 수집 결과 저장 규칙을 확인한다 (Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CrawlIngestService.class, CrawlSnapshotService.class})
class CrawlIngestServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired CrawlIngestService service;
    @Autowired CrawlSnapshotService snapshotService;
    @Autowired ProductStoreRepository productStoreRepository;
    @Autowired PriceHistoryRepository priceHistoryRepository;
    @Autowired StockHistoryRepository stockHistoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired StoreRepository storeRepository;
    @Autowired TestEntityManager em;

    private static final String URL = "https://www.compuzone.co.kr/product/product_detail.htm?ProductNo=1234579";

    private static final Instant CRAWLED_AT = Instant.parse("2026-11-30T14:40:08Z");

    private static CrawlResultMessage message(String url, String name, boolean inStock, Long price) {
        return new CrawlResultMessage("컴퓨존", "GraphicsCard", name, url, inStock, price, CRAWLED_AT);
    }

    private ProductStore stored(String url) {
        em.flush();
        em.clear();
        return productStoreRepository.findByProductUrl(url).orElseThrow();
    }

    private long historyCount(ProductStore ps) {
        return priceHistory(ps).size();
    }

    private List<PriceChange> priceHistory(ProductStore ps) {
        return priceHistoryRepository.findSince(List.of(ps.getProductStoreId()), LocalDate.EPOCH.atStartOfDay());
    }

    private List<StockChange> stockHistory(ProductStore ps) {
        return stockHistoryRepository.findSince(List.of(ps.getProductStoreId()), LocalDate.EPOCH.atStartOfDay());
    }

    @Test
    void 처음_받으면_판매처_제품과_가격_이력을_만든다() {
        service.ingest(message(URL, "[MSI] 지포스 RTX 5060 Ti  벤투스 8GB", true, 779_000L));

        ProductStore ps = stored(URL);
        assertThat(ps.getAvailability()).isEqualTo(1);
        assertThat(ps.getCurrentPrice()).isEqualTo(779_000L);
        assertThat(ps.getProduct().getModelName()).isEqualTo("[MSI] 지포스 RTX 5060 Ti 벤투스 8GB");  // 공백 정리
        assertThat(ps.getStore().getName()).isEqualTo("컴퓨존");
        assertThat(historyCount(ps)).isEqualTo(1);
    }

    @Test
    void 갱신_시각과_이력은_처리한_때가_아니라_수집한_때로_남긴다() {
        service.ingest(message(URL, "RTX 5060 Ti A", true, 779_000L));

        ProductStore ps = stored(URL);
        LocalDateTime crawledAt = LocalDateTime.ofInstant(CRAWLED_AT, ZoneId.systemDefault());
        assertThat(ps.getLastUpdated()).isEqualTo(crawledAt);
        assertThat(priceHistory(ps))
                .extracting(PriceChange::recordedAt).containsExactly(crawledAt);
        assertThat(stockHistory(ps))
                .extracting(StockChange::recordedAt).containsExactly(crawledAt);
    }

    @Test
    void 같은_가격이면_이력을_늘리지_않고_가격이_바뀌면_남긴다() {
        service.ingest(message(URL, "RTX 5060 Ti A", true, 779_000L));
        service.ingest(message(URL, "RTX 5060 Ti A", true, 779_000L));
        assertThat(historyCount(stored(URL))).isEqualTo(1);

        service.ingest(message(URL, "RTX 5060 Ti A", true, 759_000L));
        ProductStore ps = stored(URL);
        assertThat(ps.getCurrentPrice()).isEqualTo(759_000L);
        assertThat(historyCount(ps)).isEqualTo(2);
    }

    @Test
    void 품절이면_재고만_0으로_바꾸고_직전_가격을_유지한다() {
        service.ingest(message(URL, "RTX 5060 Ti A", true, 779_000L));
        service.ingest(message(URL, "RTX 5060 Ti A", false, null));

        ProductStore ps = stored(URL);
        assertThat(ps.getAvailability()).isZero();
        assertThat(ps.getCurrentPrice()).isEqualTo(779_000L);
        assertThat(historyCount(ps)).isEqualTo(1);
    }

    @Test
    void 처음부터_품절이면_가격_없이_저장한다() {
        service.ingest(message(URL, "RTX 5060 Ti A", false, null));

        ProductStore ps = stored(URL);
        assertThat(ps.getAvailability()).isZero();
        assertThat(ps.getCurrentPrice()).isNull();
        assertThat(historyCount(ps)).isZero();
    }

    @Test
    void 재고_이력은_처음과_재고가_바뀔_때만_남긴다() {
        service.ingest(message(URL, "RTX 5060 Ti A", true, 779_000L));
        service.ingest(message(URL, "RTX 5060 Ti A", true, 759_000L));  // 가격만 바뀜
        service.ingest(message(URL, "RTX 5060 Ti A", false, null));
        service.ingest(message(URL, "RTX 5060 Ti A", false, null));
        service.ingest(message(URL, "RTX 5060 Ti A", true, 759_000L));

        assertThat(stockHistory(stored(URL)))
                .extracting(StockChange::availability).containsExactly(1, 0, 1);
    }

    @Test
    void 같은_제품명은_하나의_제품으로_묶이고_판매처는_한_번만_만든다() {
        service.ingest(message(URL, "RTX 5060 Ti A", true, 779_000L));
        service.ingest(message(URL + "&dup=1", "RTX 5060 Ti A", true, 769_000L));
        em.flush();

        assertThat(productRepository.findByModelName("RTX 5060 Ti A")).isPresent();
        assertThat(productRepository.count()).isEqualTo(1);
        assertThat(storeRepository.count()).isEqualTo(1);
        assertThat(productStoreRepository.count()).isEqualTo(2);
    }

    /** 재고 있음으로 알린 제품을 저장하고, 다른 제품만 있는 목록을 times번 받는다 */
    private void vanish(int times) {
        service.ingest(message(URL, "[MSI] 지포스 RTX 5060 Ti 벤투스 8GB", true, 779_000L));
        stored(URL).startTracking();
        for (int i = 0; i < times; i++) {
            snapshotService.countMissing(new CrawlSnapshotMessage("컴퓨존", "RTX 5060 Ti", List.of("https://other")));
        }
    }

    @Test
    void 목록에서_3회_연속_사라졌다_재고_있음으로_돌아오면_재입고로_알린다() {
        vanish(3);
        assertThat(stored(URL).isVanished()).isTrue();
        assertThat(stored(URL).getAvailability()).isEqualTo(1);  // 품절로 바꾸지는 않는다

        service.ingest(message(URL, "[MSI] 지포스 RTX 5060 Ti 벤투스 8GB", true, 779_000L));

        ProductStore ps = stored(URL);
        assertThat(ps.getLastNotifiedAvailability()).isZero();  // 현재 재고(1)와 달라 재고 변화 감지가 알린다
        assertThat(ps.getMissingCount()).isZero();
    }

    @Test
    void 잠깐_빠졌다_돌아오면_알리지_않고_횟수만_되돌린다() {
        vanish(2);

        service.ingest(message(URL, "[MSI] 지포스 RTX 5060 Ti 벤투스 8GB", true, 779_000L));

        ProductStore ps = stored(URL);
        assertThat(ps.getLastNotifiedAvailability()).isEqualTo(1);
        assertThat(ps.getMissingCount()).isZero();
    }

    @Test
    void 목록에_있는_제품과_다른_모델_다른_판매처_제품은_세지_않는다() {
        service.ingest(message(URL, "[MSI] 지포스 RTX 5060 Ti 벤투스 8GB", true, 779_000L));

        snapshotService.countMissing(new CrawlSnapshotMessage("컴퓨존", "RTX 5060 Ti", List.of(URL)));
        snapshotService.countMissing(new CrawlSnapshotMessage("컴퓨존", "RTX 5060", List.of("https://other")));
        snapshotService.countMissing(new CrawlSnapshotMessage("아이코다", "RTX 5060 Ti", List.of("https://other")));
        snapshotService.countMissing(new CrawlSnapshotMessage("컴퓨존", "RTX 9999", List.of("https://other")));

        assertThat(stored(URL).getMissingCount()).isZero();
    }
}
