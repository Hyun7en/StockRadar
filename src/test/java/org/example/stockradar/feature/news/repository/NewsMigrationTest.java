package org.example.stockradar.feature.news.repository;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/** V25: 전에 올린 뉴스는 나온 날짜가 올린 날짜가 되고, 모델과 볼 수 있는 것은 비어 있다 (#359, Docker 필요) */
@Testcontainers
class NewsMigrationTest {

    @Container
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Test
    void 전에_올린_뉴스의_날짜는_올린_날짜가_된다() throws SQLException {
        migrateTo("24");
        try (Connection connection = mysql.createConnection(""); Statement statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO news (url, title, source, category, summary, created_at) "
                    + "VALUES ('https://example.com/a', '제목', '매체', 'NEWS', '소개', '2026-12-25 23:59:59')");

            migrateTo("25");

            try (ResultSet news = statement.executeQuery("SELECT CAST(published_on AS CHAR), model, points FROM news")) {
                assertThat(news.next()).isTrue();
                assertThat(news.getString(1)).isEqualTo("2026-12-25");
                assertThat(news.getString(2)).isNull();
                assertThat(news.getString(3)).isNull();
            }
        }
    }

    private static void migrateTo(String version) {
        Flyway.configure().dataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword())
                .target(version).load().migrate();
    }
}
