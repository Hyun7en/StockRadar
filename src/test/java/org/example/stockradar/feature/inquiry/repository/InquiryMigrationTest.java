package org.example.stockradar.feature.inquiry.repository;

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

/** V23: 전에 쓴 문의는 기타가 되고, 전에 보낸 답변은 새 답변이 아니며 제목도 남는다 (#342, Docker 필요) */
@Testcontainers
class InquiryMigrationTest {

    @Container
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Test
    void 전에_쓴_문의는_기타가_되고_전에_보낸_답변은_새_답변이_아니다() throws SQLException {
        migrateTo("22");
        try (Connection connection = mysql.createConnection(""); Statement statement = connection.createStatement()) {
            for (int category = 1; category <= 5; category++) {
                statement.executeUpdate("INSERT INTO customer_inquiry (inquiry_title, inquiry_content, inquiry_category, inquiry_status) VALUES ('문의', '내용', " + category + ", 1)");
            }
            statement.executeUpdate("INSERT INTO inquiry_processing (inquiry_id, processing_title, processing_content) VALUES (1, '전에 쓴 제목', '답변')");

            migrateTo("23");

            try (ResultSet inquiry = statement.executeQuery("SELECT COUNT(*), SUM(inquiry_category = 5), SUM(updated_at IS NULL) FROM customer_inquiry")) {
                assertThat(inquiry.next()).isTrue();
                assertThat(inquiry.getInt(1)).isEqualTo(5);
                assertThat(inquiry.getInt(2)).isEqualTo(5);
                assertThat(inquiry.getInt(3)).isEqualTo(5);
            }
            try (ResultSet answer = statement.executeQuery("SELECT processing_title, processing_content, unread, updated_at FROM inquiry_processing")) {
                assertThat(answer.next()).isTrue();
                assertThat(answer.getString("processing_title")).isEqualTo("전에 쓴 제목");
                assertThat(answer.getString("processing_content")).isEqualTo("답변");
                assertThat(answer.getBoolean("unread")).isFalse();
                assertThat(answer.getObject("updated_at")).isNull();
            }
        }
    }

    private static void migrateTo(String version) {
        Flyway.configure().dataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword())
                .target(version).load().migrate();
    }
}
