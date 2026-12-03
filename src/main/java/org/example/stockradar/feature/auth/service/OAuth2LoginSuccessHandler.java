package org.example.stockradar.feature.auth.service;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.jwt.AuthCookieManager;
import org.example.stockradar.feature.auth.jwt.JwtTokenProvider;
import org.example.stockradar.feature.auth.jwt.RefreshTokenRedisService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OAuth2LoginSuccessHandler implements AuthenticationSuccessHandler {

    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenRedisService refreshTokenRedisService;
    private final AuthCookieManager authCookieManager;

    /** 로그인이 끝나면 돌아갈 React 화면 주소 (app.frontend-url, ADR 0010) */
    @Value("${app.frontend-url}")
    private String frontendUrl;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {

        // 1) OAuth2User
        OAuth2User oAuth2User = (OAuth2User) authentication.getPrincipal();
        Map<String, Object> attributes = oAuth2User.getAttributes();

        // 2) 모든 소셜(Naver/Discord)에서 "memberId"를 넣어두었으므로
        String memberId = (String) attributes.get("memberId");
        if (memberId == null) {
            response.sendRedirect(frontendUrl + OAuth2LoginFailureHandler.LOGIN_ERROR_PATH);
            return;
        }

        // 3) JWT 생성 + 세션 ID 발급
        String accessToken = jwtTokenProvider.generateAccessToken(memberId);
        String sessionId = UUID.randomUUID().toString();

        // 4) Redis에 SESSION_ID → memberId 저장 (refresh 용도)
        refreshTokenRedisService.saveSession(sessionId, memberId, jwtTokenProvider.getRefreshTokenValidity());

        // 5) 쿠키 발급 (HttpOnly, Secure, SameSite=Lax)
        authCookieManager.addCookie(response, AuthCookieManager.ACCESS_TOKEN, accessToken,
                Duration.ofMillis(jwtTokenProvider.getAccessTokenValidity()));
        authCookieManager.addCookie(response, AuthCookieManager.SESSION_ID, sessionId,
                Duration.ofMillis(jwtTokenProvider.getRefreshTokenValidity()));

        // 6) React 홈으로
        authCookieManager.deleteCookie(response, SocialLinkIntentStore.COOKIE);
        // 내 정보에서 연결을 요청했으면 내 정보로, 아니면 홈으로
        if (Boolean.TRUE.equals(attributes.get("linking"))) {
            response.sendRedirect(frontendUrl + "/profile?linked=" + attributes.get("provider"));
        } else {
            response.sendRedirect(frontendUrl + "/");
        }
    }
}
