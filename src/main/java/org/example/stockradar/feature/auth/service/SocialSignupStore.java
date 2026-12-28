package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.UUID;

/**
 * 소셜 로그인은 했지만 아직 가입하지 않은 계정 (#320, ADR 0033).
 * 토큰을 쿠키로 주고, 가입 화면이 끝날 때까지만 Redis에 둔다. 가입하기 전에는 DB에 아무것도 남기지 않는다.
 */
@Component
@RequiredArgsConstructor
public class SocialSignupStore {

    public static final String COOKIE = "SOCIAL_SIGNUP";
    public static final Duration TTL = Duration.ofMinutes(10);

    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;

    /** remember: 소셜 로그인을 시작할 때 "로그인 상태 유지"를 골랐는지 */
    public record Pending(SocialAccount account, boolean remember) {
    }

    /** 가입 대기를 남기고 쿠키에 담을 토큰을 돌려준다 */
    public String create(SocialAccount account, boolean remember) {
        String token = UUID.randomUUID().toString();
        redisTemplate.opsForValue().set(key(token), objectMapper.writeValueAsString(new Pending(account, remember)), TTL);
        return token;
    }

    /** 없거나 끝났으면 null. 닉네임이 겹치면 다시 쓰므로 지우지 않는다 */
    public Pending find(String token) {
        String value = token == null ? null : redisTemplate.opsForValue().get(key(token));
        return value == null ? null : objectMapper.readValue(value, Pending.class);
    }

    public void delete(String token) {
        redisTemplate.delete(key(token));
    }

    private static String key(String token) {
        return "SOCIAL_SIGNUP:" + token;
    }
}
