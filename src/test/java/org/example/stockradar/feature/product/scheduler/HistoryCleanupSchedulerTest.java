package org.example.stockradar.feature.product.scheduler;

import org.example.stockradar.feature.product.dto.PriceChange;
import org.example.stockradar.feature.product.entity.*;
import org.example.stockradar.feature.product.repository.PriceHistoryRepository;
import org.example.stockradar.feature.product.repository.StockHistoryRepository;
import org.flywaydb.core.Flyway;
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

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 가격·재고 이력 보관 1년과 V4 마이그레이션을 실제 MySQL 8에서 확인한다 (Docker 필요, ADR 0013) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(HistoryCleanupScheduler.class)
class HistoryCleanupSchedulerTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired TestEntityManager em;
    @Autowired HistoryCleanupScheduler scheduler;
    @Autowired PriceHistoryRepository priceHistoryRepository;
    @Autowired StockHistoryRepository stockHistoryRepository;

    @Test
    void 일년이_지난_가격과_재고_이력만_지운다() {
        Category category = em.persist(Category.builder().categoryName("GraphicsCard").build());
        Store store = em.persist(Store.builder().name("컴퓨존").build());
        Product product = em.persist(Product.builder().productName("RTX 5060").modelName("RTX 5060").category(category).build());
        LocalDateTime now = LocalDateTime.now();
        ProductStore ps = em.persist(ProductStore.builder().product(product).store(store).productUrl("https://x/1")
                .availability(1).currentPrice(700_000L).lastUpdated(now).build());
        for (int days : new int[]{366, 364, 31}) {
            em.persist(PriceHistory.builder().productStore(ps).price((long) days).recordedAt(now.minusDays(days)).build());
            em.persist(StockHistory.builder().productStore(ps).availability(1).recordedAt(now.minusDays(days)).build());
        }
        em.flush();

        scheduler.deleteExpiredHistory();
        em.clear();

        List<Long> ids = List.of(ps.getProductStoreId());
        LocalDateTime all = LocalDate.EPOCH.atStartOfDay();
        assertThat(priceHistoryRepository.findSince(ids, all))
                .extracting(PriceChange::price).containsExactly(364L, 31L);
        assertThat(stockHistoryRepository.findSince(ids, all)).hasSize(2);
    }

    @Test
    void V4는_이미_있는_제품의_재고를_첫_기록으로_남긴다() throws Exception {
        try (MySQLContainer old = new MySQLContainer("mysql:8.4")) {
            old.start();
            var flyway = Flyway.configure().dataSource(old.getJdbcUrl(), old.getUsername(), old.getPassword());
            flyway.target("3").load().migrate();
            try (Connection c = DriverManager.getConnection(old.getJdbcUrl(), old.getUsername(), old.getPassword());
                 Statement s = c.createStatement()) {
                s.execute("INSERT INTO store (store_name) VALUES ('s')");
                s.execute("INSERT INTO product (product_name, model_name) VALUES ('p', 'p')");
                s.execute("INSERT INTO product_store (product_id, store_id, product_url, availability, last_updated) "
                        + "VALUES (1, 1, 'u', 0, '2026-12-01 09:00:00')");
                flyway.target("4").load().migrate();
                try (ResultSet r = s.executeQuery("SELECT availability, recorded_at FROM stock_history")) {
                    assertThat(r.next()).isTrue();
                    assertThat(r.getInt(1)).isZero();
                    assertThat(r.getString(2)).startsWith("2026-12-01 09:00:00");
                    assertThat(r.next()).isFalse();
                }
            }
        }
    }
}
