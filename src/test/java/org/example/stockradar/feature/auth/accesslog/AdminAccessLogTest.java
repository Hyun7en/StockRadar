package org.example.stockradar.feature.auth.accesslog;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** 접속기록의 저장과 1년 보관을 실제 MySQL에서 확인한다 (#283) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(AdminAccessLogCleanupScheduler.class)
class AdminAccessLogTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired AdminAccessLogRepository repository;
    @Autowired AdminAccessLogCleanupScheduler scheduler;
    @Autowired JdbcTemplate jdbc;

    @Test
    void 일년이_지난_기록만_지운다() {
        LocalDateTime yearAgo = LocalDateTime.now().minusYears(1);
        save(yearAgo.minusMinutes(1), "/지난");
        save(yearAgo.plusMinutes(1), "/남는");
        save(LocalDateTime.now(), "/방금");

        scheduler.deleteOldLogs();

        assertThat(jdbc.queryForList("SELECT path FROM admin_access_log ORDER BY accessed_at", String.class))
                .containsExactly("/남는", "/방금");
    }

    @Test
    void 긴_주소와_IPv6도_칸에_들어간다() {
        repository.save(new AdminAccessLog(1L, LocalDateTime.now(), "2001:0db8:85a3:0000:0000:8a2e:0370:7334", "DELETE", "/" + "a".repeat(600)));

        assertThat(jdbc.queryForObject("SELECT CHAR_LENGTH(path) FROM admin_access_log", Integer.class)).isEqualTo(500);
    }

    private void save(LocalDateTime accessedAt, String path) {
        repository.save(new AdminAccessLog(1L, accessedAt, "1.2.3.4", "GET", path));
    }
}
