package org.example.stockradar.feature.notification.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.notification.dto.NotificationSettingsDto;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 알림 설정을 동시에 저장해도 회원·채널마다 한 행이고 둘 다 성공한다 (#218). 실제 MySQL에서 확인한다 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(NotificationSettingService.class)
class NotificationSettingConcurrencyTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    private static final NotificationSettingsDto EMAIL_ONLY = new NotificationSettingsDto(true, false, false);
    private static final NotificationSettingsDto DISCORD_ONLY = new NotificationSettingsDto(false, false, true);
    private static final int ROUNDS = 10; // 한 번으로는 겹치지 않을 수 있어 여러 회원으로 되풀이한다

    @Autowired NotificationSettingService service;
    @Autowired MemberRepository memberRepository;
    @Autowired JdbcTemplate jdbc;

    private String newMember() {
        String memberId = UUID.randomUUID() + "@test.com";
        memberRepository.save(new Member(memberId, "", "m" + memberId.substring(0, 8), null, Role.MEMBER));
        return memberId;
    }

    private int rows(String memberId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notification_settings s JOIN member m ON m.member_code = s.member_code "
                + "WHERE m.member_id = ?", Integer.class, memberId);
    }

    /** 두 요청을 한꺼번에 출발시키고, 하나라도 실패하면 그 예외를 던진다 */
    private void saveTogether(String memberId) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Future<?> a = pool.submit(() -> { start.await(); service.updateSettings(memberId, EMAIL_ONLY); return null; });
            Future<?> b = pool.submit(() -> { start.await(); service.updateSettings(memberId, DISCORD_ONLY); return null; });
            start.countDown();
            a.get(30, TimeUnit.SECONDS);
            b.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void 처음_저장을_동시에_두_번_해도_채널마다_한_행이고_둘_다_성공한다() throws Exception {
        for (int i = 0; i < ROUNDS; i++) {
            String memberId = newMember(); // 소셜 가입처럼 설정 행이 없다

            saveTogether(memberId);

            assertThat(rows(memberId)).isEqualTo(3);
            assertThat(service.getActiveChannels(memberId)).isIn(List.of(NotificationChannel.EMAIL), List.of(NotificationChannel.DISCORD));
        }
    }

    @Test
    void 설정이_있는_회원이_동시에_두_번_저장해도_둘_다_성공한다() throws Exception {
        for (int i = 0; i < ROUNDS; i++) {
            String memberId = newMember();
            service.updateSettings(memberId, new NotificationSettingsDto(false, true, false));

            saveTogether(memberId);

            assertThat(rows(memberId)).isEqualTo(3);
            assertThat(service.getActiveChannels(memberId)).isIn(List.of(NotificationChannel.EMAIL), List.of(NotificationChannel.DISCORD));
        }
    }

    @Test
    void 저장하면_있던_행을_고치고_다시_넣지_않는다() {
        String memberId = newMember();
        service.updateSettings(memberId, EMAIL_ONLY);
        List<Long> ids = jdbc.queryForList("SELECT s.id FROM notification_settings s JOIN member m ON m.member_code = s.member_code "
                + "WHERE m.member_id = ? ORDER BY s.id", Long.class, memberId);

        service.updateSettings(memberId, DISCORD_ONLY);

        assertThat(jdbc.queryForList("SELECT s.id FROM notification_settings s JOIN member m ON m.member_code = s.member_code "
                + "WHERE m.member_id = ? ORDER BY s.id", Long.class, memberId)).isEqualTo(ids);
        assertThat(service.getNotificationSettings(memberId)).isEqualTo(DISCORD_ONLY);
    }

    @Test
    void V10은_겹친_행에서_마지막_것만_남기고_같은_채널을_또_넣지_못하게_한다() throws Exception {
        try (MySQLContainer old = new MySQLContainer("mysql:8.4")) {
            old.start();
            var flyway = Flyway.configure().dataSource(old.getJdbcUrl(), old.getUsername(), old.getPassword());
            flyway.target("8").load().migrate();
            try (Connection c = DriverManager.getConnection(old.getJdbcUrl(), old.getUsername(), old.getPassword());
                 Statement s = c.createStatement()) {
                s.execute("INSERT INTO member (member_id, member_pw, nickname, role, created_at, last_modified_at) "
                        + "VALUES ('a@test.com', '', '회원1', 'MEMBER', NOW(), NOW()), ('b@test.com', '', '회원2', 'MEMBER', NOW(), NOW())");
                // 회원 1: 동시에 두 번 처음 저장해 6행 (나중 저장은 디스코드만 켬)
                s.execute("INSERT INTO notification_settings (member_code, channel, enabled) VALUES "
                        + "(1, 'EMAIL', 1), (1, 'SMS', 0), (1, 'DISCORD', 0), (1, 'EMAIL', 0), (1, 'SMS', 0), (1, 'DISCORD', 1), "
                        + "(2, 'EMAIL', 1), (2, 'SMS', 0), (2, 'DISCORD', 0)");

                flyway.target("latest").load().migrate();

                try (ResultSet r = s.executeQuery("SELECT member_code, channel, enabled FROM notification_settings ORDER BY member_code, id")) {
                    StringBuilder left = new StringBuilder();
                    while (r.next()) {
                        left.append(r.getLong(1)).append(':').append(r.getString(2)).append('=').append(r.getBoolean(3)).append(' ');
                    }
                    assertThat(left.toString().trim()).isEqualTo(
                            "1:EMAIL=false 1:SMS=false 1:DISCORD=true 2:EMAIL=true 2:SMS=false 2:DISCORD=false");
                }
                assertThatThrownBy(() -> s.execute("INSERT INTO notification_settings (member_code, channel, enabled) VALUES (2, 'EMAIL', 0)"))
                        .isInstanceOf(SQLException.class).hasMessageContaining("Duplicate");
            }
        }
    }
}
