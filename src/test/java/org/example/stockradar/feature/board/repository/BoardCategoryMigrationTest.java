package org.example.stockradar.feature.board.repository;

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

/** V11: 말머리가 생기기 전에 쓴 글은 자유가 되고 모델은 비어 있다 (#255, Docker 필요) */
@Testcontainers
class BoardCategoryMigrationTest {

    @Container
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Test
    void 전에_쓴_글은_자유가_된다() throws SQLException {
        migrateTo("10");
        try (Connection connection = mysql.createConnection(""); Statement statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO board (board_title, created_at, view_count) VALUES ('전에 쓴 글', NOW(6), 0)");

            migrateTo("11");

            try (ResultSet board = statement.executeQuery("SELECT category, model FROM board")) {
                assertThat(board.next()).isTrue();
                assertThat(board.getString("category")).isEqualTo("FREE");
                assertThat(board.getString("model")).isNull();
            }
        }
    }

    private static void migrateTo(String version) {
        Flyway.configure().dataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword())
                .target(version).load().migrate();
    }
}
