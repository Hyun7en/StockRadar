package org.example.stockradar.feature.auth.jwt;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 인증 쿠키(SESSION_ID) 발급/삭제를 한 곳에서 처리.
 * HttpOnly + SameSite=Lax 고정, Secure는 app.cookie.secure 설정(운영 true).
 */
@Component
public class AuthCookieManager {

    public static final String SESSION_ID = "SESSION_ID";

    /** Max-Age 없이 내려 브라우저를 닫으면 지워지는 쿠키 */
    public static final Duration UNTIL_BROWSER_CLOSES = Duration.ofSeconds(-1);

    private final boolean secure;

    public AuthCookieManager(@Value("${app.cookie.secure:true}") boolean secure) {
        this.secure = secure;
    }

    /** 로그인 쿠키. 유지를 고르지 않았으면 브라우저를 닫을 때 지워진다 (#164) */
    public void addLoginCookie(HttpServletResponse response, String sessionId, boolean remember) {
        addCookie(response, SESSION_ID, sessionId, remember ? RefreshTokenRedisService.REMEMBER_TTL : UNTIL_BROWSER_CLOSES);
    }

    public void addCookie(HttpServletResponse response, String name, String value, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public void deleteCookie(HttpServletResponse response, String name) {
        addCookie(response, name, "", Duration.ZERO);
    }
}
