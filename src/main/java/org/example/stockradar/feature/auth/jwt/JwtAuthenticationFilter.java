package org.example.stockradar.feature.auth.jwt;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;

/**
 * 쿠키로 이 요청이 어느 회원의 것인지 정한다.
 * ACCESS_TOKEN이 만료됐거나 없어도 세션(SESSION_ID)이 살아 있으면 이 요청부터 로그인으로 보고 새 토큰을 응답에 싣는다 (ADR 0019)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;
    private final CustomUserDetailsService customUserDetailsService;
    private final RefreshTokenRedisService refreshTokenRedisService;
    private final AuthCookieManager authCookieManager;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String token = getCookie(request, AuthCookieManager.ACCESS_TOKEN);

        if (StringUtils.hasText(token) && jwtTokenProvider.validateToken(token)) {
            authenticate(jwtTokenProvider.getMemberIdFromToken(token));
        } else {
            renewFromSession(getCookie(request, AuthCookieManager.SESSION_ID), response);
        }

        filterChain.doFilter(request, response);
    }

    private void renewFromSession(String sessionId, HttpServletResponse response) {
        String memberId = findSessionMember(sessionId);
        if (memberId == null || !authenticate(memberId)) return;

        authCookieManager.addCookie(response, AuthCookieManager.ACCESS_TOKEN, jwtTokenProvider.generateAccessToken(memberId), AuthCookieManager.UNTIL_BROWSER_CLOSES);

        // "로그인 상태 유지"를 고른 세션은 쓸 때마다 늘어난다. 쿠키도 같은 수명으로 다시 준다 (#164)
        Duration extended = refreshTokenRedisService.extendIfRemembered(sessionId);
        if (extended != null) {
            authCookieManager.addCookie(response, AuthCookieManager.SESSION_ID, sessionId, extended);
        }
    }

    /** 살아 있는 세션의 회원. Redis가 멈춰도 공개 화면은 열리도록 확인하지 못하면 비로그인으로 본다 */
    private String findSessionMember(String sessionId) {
        if (!StringUtils.hasText(sessionId)) return null;
        try {
            return refreshTokenRedisService.getMemberId(sessionId);
        } catch (DataAccessException e) {
            log.warn("세션을 확인하지 못해 비로그인으로 처리: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    /** 이 요청을 회원의 요청으로 본다. 없는 회원이면 비로그인으로 두고 false */
    private boolean authenticate(String memberId) {
        try {
            UserDetails userDetails = customUserDetailsService.loadUserByUsername(memberId);

            UsernamePasswordAuthenticationToken authToken =
                    new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
            SecurityContextHolder.getContext().setAuthentication(authToken);
            return true;
        } catch (UsernameNotFoundException e) {
            // 탈퇴한 회원의 토큰이 다른 기기에 남아 있으면 비로그인으로 본다 (#167)
            log.info("회원이 없는 토큰이라 비로그인으로 처리");
            return false;
        }
    }

    private String getCookie(HttpServletRequest request, String cookieName) {
        if (request.getCookies() == null) return null;
        return Arrays.stream(request.getCookies())
                .filter(c -> cookieName.equals(c.getName()))
                .map(Cookie::getValue)
                .findFirst()
                .orElse(null);
    }
}
