package org.example.stockradar.feature.auth.jwt;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 회원 기준으로 세션을 모두 끊을 수 있어야 한다 (#111). 실제 Redis에서 확인 */
@Testcontainers
class RefreshTokenRedisServiceTest {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static LettuceConnectionFactory factory;
    static StringRedisTemplate template;
    static RefreshTokenRedisService sessions;

    @BeforeAll
    static void setUp() {
        factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration(redis.getHost(), redis.getMappedPort(6379)));
        factory.afterPropertiesSet();
        template = new StringRedisTemplate(factory);
        template.afterPropertiesSet();
        sessions = new RefreshTokenRedisService(template);
    }

    @AfterAll
    static void tearDown() {
        factory.destroy();
    }

    /** 남은 시간. 방금 정한 값과 비교하므로 1분 오차를 허용한다 */
    private static void assertTtl(String key, Duration expected) {
        assertThat(Duration.ofSeconds(template.getExpire(key))).isBetween(expected.minusMinutes(1), expected);
    }

    @Test
    void 회원의_세션을_모두_끊으면_다른_회원_세션은_남는다() {
        String me = UUID.randomUUID() + "@test.com";
        String other = UUID.randomUUID() + "@test.com";
        sessions.saveSession("a-" + me, me, false);
        sessions.saveSession("b-" + me, me, false);
        sessions.saveSession("c-" + other, other, false);

        sessions.deleteAllSessions(me);

        assertThat(sessions.getMemberId("a-" + me)).isNull();
        assertThat(sessions.getMemberId("b-" + me)).isNull();
        assertThat(sessions.getMemberId("c-" + other)).isEqualTo(other);
    }

    @Test
    void 로그아웃한_세션은_목록에서도_빠진다() {
        String me = UUID.randomUUID() + "@test.com";
        sessions.saveSession("a-" + me, me, false);
        sessions.saveSession("b-" + me, me, false);

        sessions.deleteRefreshToken("a-" + me);
        sessions.deleteAllSessions(me);

        assertThat(sessions.getMemberId("a-" + me)).isNull();
        assertThat(sessions.getMemberId("b-" + me)).isNull();
    }

    // --- 로그인 상태 유지 (#164) ---

    @Test
    void 유지를_고르지_않은_세션은_1일이고_써도_늘어나지_않는다() {
        String id = UUID.randomUUID().toString();
        sessions.saveSession(id, id + "@test.com", false);
        assertTtl("SESSION:" + id, Duration.ofDays(1));

        template.expire("SESSION:" + id, Duration.ofHours(3));

        assertThat(sessions.extendIfRemembered(id)).isNull();
        assertTtl("SESSION:" + id, Duration.ofHours(3));
    }

    @Test
    void 유지를_고른_세션은_14일이고_쓰면_다시_14일이_된다() {
        String id = UUID.randomUUID().toString();
        sessions.saveSession(id, id + "@test.com", true);
        assertTtl("SESSION:" + id, Duration.ofDays(14));

        template.expire("SESSION:" + id, Duration.ofHours(3));

        assertThat(sessions.extendIfRemembered(id)).isEqualTo(Duration.ofDays(14));
        assertTtl("SESSION:" + id, Duration.ofDays(14));
    }

    @Test
    void 요청마다_불러도_하루에_한_번만_늘린다() {
        String id = UUID.randomUUID().toString();
        sessions.saveSession(id, id + "@test.com", true);

        assertThat(sessions.extendIfRemembered(id)).as("방금 로그인").isNull();

        template.expire("SESSION:" + id, Duration.ofDays(13).plusHours(1)); // 23시간 지난 상태
        assertThat(sessions.extendIfRemembered(id)).isNull();
        assertTtl("SESSION:" + id, Duration.ofDays(13).plusHours(1));

        template.expire("SESSION:" + id, Duration.ofDays(13).minusHours(1)); // 25시간 지난 상태
        assertThat(sessions.extendIfRemembered(id)).isEqualTo(Duration.ofDays(14));
        assertThat(sessions.extendIfRemembered(id)).as("방금 늘렸다").isNull();
        assertTtl("SESSION:" + id, Duration.ofDays(14));
    }

    @Test
    void 유지를_골라도_처음_로그인부터_30일을_넘기지_않는다() {
        String id = UUID.randomUUID().toString();
        sessions.saveSession(id, id + "@test.com", true);
        assertTtl("SESSION_REMEMBER:" + id, Duration.ofDays(30));

        // 28일 지났고, 세션은 3시간 남은 상태
        template.expire("SESSION_REMEMBER:" + id, Duration.ofDays(2));
        template.expire("SESSION:" + id, Duration.ofHours(3));

        assertThat(sessions.extendIfRemembered(id)).isBetween(Duration.ofDays(2).minusMinutes(1), Duration.ofDays(2));
        assertTtl("SESSION:" + id, Duration.ofDays(2));
        assertThat(sessions.extendIfRemembered(id)).as("한도까지 늘린 뒤에는 그대로 둔다").isNull();
    }

    @Test
    void 로그아웃한_세션은_연장해도_되살아나지_않는다() {
        String id = UUID.randomUUID().toString();
        sessions.saveSession(id, id + "@test.com", true);

        sessions.deleteRefreshToken(id);

        assertThat(sessions.extendIfRemembered(id)).isNull();
        assertThat(sessions.getMemberId(id)).isNull();
    }

    @Test
    void 나중에_유지_없이_로그인해도_유지_중인_기기까지_모두_끊을_수_있다() {
        String me = UUID.randomUUID() + "@test.com";
        sessions.saveSession("home-" + me, me, true);
        sessions.saveSession("cafe-" + me, me, false);
        // 1일짜리 로그인이 목록 수명을 줄이면 하루 뒤 비밀번호를 재설정해도 home이 살아남는다
        assertTtl("MEMBER_SESSIONS:" + me, Duration.ofDays(30));

        sessions.deleteAllSessions(me);

        assertThat(sessions.getMemberId("home-" + me)).isNull();
        assertThat(sessions.getMemberId("cafe-" + me)).isNull();
        assertThat(template.hasKey("SESSION_REMEMBER:home-" + me)).isFalse();
    }

    @Test
    void 지금_쓰는_세션만_남기고_끊을_수_있다() {
        String me = UUID.randomUUID() + "@test.com";
        sessions.saveSession("this-" + me, me, true);
        sessions.saveSession("home-" + me, me, true);
        sessions.saveSession("cafe-" + me, me, false);

        sessions.deleteOtherSessions(me, "this-" + me);

        assertThat(sessions.getMemberId("home-" + me)).isNull();
        assertThat(sessions.getMemberId("cafe-" + me)).isNull();
        assertThat(template.hasKey("SESSION_REMEMBER:home-" + me)).isFalse();
        assertThat(sessions.getMemberId("this-" + me)).isEqualTo(me);
        assertThat(template.hasKey("SESSION_REMEMBER:this-" + me)).isTrue();
        // 남긴 세션은 목록에도 남아 다음 비밀번호 재설정 때 끊긴다
        sessions.deleteAllSessions(me);
        assertThat(sessions.getMemberId("this-" + me)).isNull();
    }
}
