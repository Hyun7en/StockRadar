package org.example.stockradar.feature.auth.service;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Arrays;
import java.util.UUID;

/**
 * 로그인한 회원의 "소셜 계정 연결" 요청 (#80).
 * 내 정보 화면에서 연결을 누르면 토큰을 쿠키로 주고, 제공자 인증이 끝나 돌아왔을 때 그 토큰으로 회원을 찾는다.
 * 이 요청이 있을 때만 소셜 계정을 기존 회원에 연결한다.
 */
@Component
@RequiredArgsConstructor
public class SocialLinkIntentStore {

    public static final String COOKIE = "OAUTH_LINK";
    public static final Duration TTL = Duration.ofMinutes(5);

    private final RedisTemplate<String, String> redisTemplate;

    /** 연결 요청을 남기고 쿠키에 담을 토큰을 돌려준다 */
    public String create(String memberId) {
        String token = UUID.randomUUID().toString();
        redisTemplate.opsForValue().set(key(token), memberId, TTL);
        return token;
    }

    /** 요청의 연결 토큰으로 회원 아이디를 꺼내고 지운다 (한 번만 쓸 수 있음). 없으면 null */
    public String consume(HttpServletRequest request) {
        String token = tokenOf(request);
        return token == null ? null : redisTemplate.opsForValue().getAndDelete(key(token));
    }

    public static boolean hasIntent(HttpServletRequest request) {
        return tokenOf(request) != null;
    }

    private static String tokenOf(HttpServletRequest request) {
        if (request.getCookies() == null) return null;
        return Arrays.stream(request.getCookies())
                .filter(c -> COOKIE.equals(c.getName()) && !c.getValue().isBlank())
                .map(Cookie::getValue)
                .findFirst()
                .orElse(null);
    }

    private static String key(String token) {
        return "OAUTH_LINK:" + token;
    }
}
