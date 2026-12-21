package org.example.stockradar.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import java.time.Duration;

/**
 * Redis 연결. 문자열 키·값(인증번호, 비밀번호 재설정 토큰 등)은 Spring Boot의 StringRedisTemplate을 쓴다.
 * (상품 캐시용 RedisTemplate<String,Object>·cacheManager는 읽는 곳이 없어 #47에서 제거)
 */
@Configuration
public class RedisConfig {

    @Bean
    public RedisConnectionFactory redisConnectionFactory(
            @Value("${spring.data.redis.host}") String host,
            @Value("${spring.data.redis.port}") int port) {

        RedisStandaloneConfiguration config = new RedisStandaloneConfiguration(host, port);
        // 기본값(60초)이면 Redis가 멈췄을 때 로그인한 사람의 모든 요청이 그만큼 멈춘다 (ADR 0019)
        return new LettuceConnectionFactory(config, LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(2)).build());
    }
}
