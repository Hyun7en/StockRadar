package org.example.stockradar.global.security;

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
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** 고정 윈도우 횟수 제한. 만료 없이 남은 키가 계속 막지 않아야 한다 (#207). 실제 Redis에서 확인 */
@Testcontainers
class RedisRateLimiterTest {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static LettuceConnectionFactory factory;
    static StringRedisTemplate template;
    static RedisRateLimiter limiter;

    @BeforeAll
    static void setUp() {
        factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration(redis.getHost(), redis.getMappedPort(6379)));
        factory.afterPropertiesSet();
        template = new StringRedisTemplate(factory);
        template.afterPropertiesSet();
        limiter = new RedisRateLimiter(template);
    }

    @AfterAll
    static void tearDown() {
        factory.destroy();
    }

    private static String newKey() {
        return "TEST:" + UUID.randomUUID();
    }

    private static long ttlMillis(String key) {
        return template.getExpire("RATE:" + key, TimeUnit.MILLISECONDS);
    }

    @Test
    void 한도까지만_허용하고_첫_호출에_만료를_건다() {
        String key = newKey();

        assertThat(limiter.tryAcquire(key, 3, Duration.ofMinutes(10))).isTrue();
        assertThat(ttlMillis(key)).isBetween(Duration.ofMinutes(9).toMillis(), Duration.ofMinutes(10).toMillis());
        assertThat(limiter.tryAcquire(key, 3, Duration.ofMinutes(10))).isTrue();
        assertThat(limiter.tryAcquire(key, 3, Duration.ofMinutes(10))).isTrue();
        assertThat(limiter.tryAcquire(key, 3, Duration.ofMinutes(10))).isFalse();
        assertThat(limiter.isBlocked(key, 3)).isTrue();
    }

    @Test
    void 다시_호출해도_만료가_늘어나지_않는다() throws InterruptedException {
        String key = newKey();
        limiter.tryAcquire(key, 5, Duration.ofSeconds(10));
        Thread.sleep(1_500);

        limiter.tryAcquire(key, 5, Duration.ofSeconds(10));

        // 처음 건 10초에서 지난 시간만큼 줄어 있어야 한다
        assertThat(ttlMillis(key)).isLessThanOrEqualTo(Duration.ofMillis(8_500).toMillis());
    }

    @Test
    void 윈도우가_지나면_다시_허용한다() throws InterruptedException {
        String key = newKey();
        limiter.tryAcquire(key, 1, Duration.ofSeconds(1));
        assertThat(limiter.tryAcquire(key, 1, Duration.ofSeconds(1))).isFalse();

        Thread.sleep(1_200);

        assertThat(limiter.isBlocked(key, 1)).isFalse();
        assertThat(limiter.tryAcquire(key, 1, Duration.ofSeconds(1))).isTrue();
    }

    @Test
    void 만료_없이_남은_키는_다음_횟수_기록에서_풀린다() {
        // 횟수를 올린 뒤 만료를 걸지 못한 상태 (연결이 끊기거나 앱이 멈춤)
        String key = newKey();
        template.opsForValue().set("RATE:" + key, "5");

        assertThat(limiter.tryAcquire(key, 3, Duration.ofMinutes(10))).isTrue();
        assertThat(ttlMillis(key)).isPositive();
    }

    @Test
    void 만료_없이_남은_키는_막혔는지_볼_때_풀린다() {
        // 로그인처럼 막혔으면 횟수를 올리지 않는 곳은 isBlocked만 계속 부른다
        String key = newKey();
        template.opsForValue().set("RATE:" + key, "5");

        assertThat(limiter.isBlocked(key, 3)).isFalse();
        assertThat(template.hasKey("RATE:" + key)).isFalse();
    }
}
