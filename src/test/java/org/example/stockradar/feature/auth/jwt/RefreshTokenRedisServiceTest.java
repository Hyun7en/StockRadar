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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 회원 기준으로 세션을 모두 끊을 수 있어야 한다 (#111). 실제 Redis에서 확인 */
@Testcontainers
class RefreshTokenRedisServiceTest {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static LettuceConnectionFactory factory;
    static RefreshTokenRedisService sessions;

    @BeforeAll
    static void setUp() {
        factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration(redis.getHost(), redis.getMappedPort(6379)));
        factory.afterPropertiesSet();
        StringRedisTemplate template = new StringRedisTemplate(factory);
        template.afterPropertiesSet();
        sessions = new RefreshTokenRedisService(template);
    }

    @AfterAll
    static void tearDown() {
        factory.destroy();
    }

    private static final long DAY = 86_400_000L;

    @Test
    void 회원의_세션을_모두_끊으면_다른_회원_세션은_남는다() {
        String me = UUID.randomUUID() + "@test.com";
        String other = UUID.randomUUID() + "@test.com";
        sessions.saveSession("a-" + me, me, DAY);
        sessions.saveSession("b-" + me, me, DAY);
        sessions.saveSession("c-" + other, other, DAY);

        sessions.deleteAllSessions(me);

        assertThat(sessions.getMemberId("a-" + me)).isNull();
        assertThat(sessions.getMemberId("b-" + me)).isNull();
        assertThat(sessions.getMemberId("c-" + other)).isEqualTo(other);
    }

    @Test
    void 로그아웃한_세션은_목록에서도_빠진다() {
        String me = UUID.randomUUID() + "@test.com";
        sessions.saveSession("a-" + me, me, DAY);
        sessions.saveSession("b-" + me, me, DAY);

        sessions.deleteRefreshToken("a-" + me);
        sessions.deleteAllSessions(me);

        assertThat(sessions.getMemberId("a-" + me)).isNull();
        assertThat(sessions.getMemberId("b-" + me)).isNull();
    }
}
