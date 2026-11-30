package org.example.stockradar.feature.crawl.service;

import org.example.stockradar.feature.crawl.dto.CrawlResultMessage;
import org.example.stockradar.feature.crawl.entity.ProductStore;
import org.example.stockradar.feature.crawl.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

/** 실제 MySQL 8 + Flyway 스키마에서 수집 결과 저장 규칙을 확인한다 (Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(CrawlIngestService.class)
class CrawlIngestServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @Autowired CrawlIngestService service;
    @Autowired ProductStoreRepository productStoreRepository;
    @Autowired PriceHistoryRepository priceHistoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired StoreRepository storeRepository;
    @Autowired TestEntityManager em;

    private static final String URL = "https://www.compuzone.co.kr/product/product_detail.htm?ProductNo=1234579";

    private static CrawlResultMessage message(String url, String name, boolean inStock, Long price) {
        return new CrawlResultMessage("컴퓨존", "GraphicsCard", name, url, inStock, price, "2026-11-30T14:40:08Z");
    }

    private ProductStore stored(String url) {
        em.flush();
        em.clear();
        return productStoreRepository.findByProductUrl(url).orElseThrow();
    }

    private long historyCount(ProductStore ps) {
        return priceHistoryRepository.findByProductStore_ProductStoreIdOrderByRecordedAtAsc(ps.getProductStoreId()).size();
    }

    @Test
    void 처음_받으면_판매처_상품과_가격_이력을_만든다() {
        service.ingest(message(URL, "[MSI] 지포스 RTX 5060 Ti  벤투스 8GB", true, 779_000L));

        ProductStore ps = stored(URL);
        assertThat(ps.getAvailability()).isEqualTo(1);
        assertThat(ps.getCurrentPrice()).isEqualTo(779_000L);
        assertThat(ps.getProduct().getModelName()).isEqualTo("[MSI] 지포스 RTX 5060 Ti 벤투스 8GB");  // 공백 정리
        assertThat(ps.getStore().getName()).isEqualTo("컴퓨존");
        assertThat(historyCount(ps)).isEqualTo(1);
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
    void 같은_상품명은_하나의_상품으로_묶이고_판매처는_한_번만_만든다() {
        service.ingest(message(URL, "RTX 5060 Ti A", true, 779_000L));
        service.ingest(message(URL + "&dup=1", "RTX 5060 Ti A", true, 769_000L));
        em.flush();

        assertThat(productRepository.findByModelName("RTX 5060 Ti A")).isPresent();
        assertThat(productRepository.count()).isEqualTo(1);
        assertThat(storeRepository.count()).isEqualTo(1);
        assertThat(productStoreRepository.count()).isEqualTo(2);
    }
}
