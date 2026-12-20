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
 * 세션 쿠키(SESSION_ID)로 이 요청이 어느 회원의 것인지 정한다 (ADR 0019).
 * 세션이 없거나 끝났으면 비로그인으로 이어 간다. 로그인이 필요한 주소인지는 SecurityConfig가 정한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** 저장소가 응답하지 않아 로그인 여부를 확인하지 못한 요청에 붙인다. 로그인하지 않은 것(401)과 구분해 503으로 답한다 */
    public static final String SESSION_UNKNOWN = "SESSION_UNKNOWN";

    private final RefreshTokenRedisService refreshTokenRedisService;
    private final CustomUserDetailsService customUserDetailsService;
    private final AuthCookieManager authCookieManager;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String sessionId = getCookie(request, AuthCookieManager.SESSION_ID);

        if (StringUtils.hasText(sessionId)) {
            try {
                authenticate(sessionId, response);
            } catch (DataAccessException e) {
                // 상품과 글 조회까지 막지 않도록 비로그인으로 이어 간다
                log.warn("세션을 확인하지 못해 비로그인으로 처리: {}", e.getClass().getSimpleName());
                request.setAttribute(SESSION_UNKNOWN, true);
            }
        }

        filterChain.doFilter(request, response);
    }

    private void authenticate(String sessionId, HttpServletResponse response) {
        String memberId = refreshTokenRedisService.getMemberId(sessionId);
        if (memberId == null) return;

        try {
            UserDetails userDetails = customUserDetailsService.loadUserByUsername(memberId);

            UsernamePasswordAuthenticationToken authToken =
                    new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
            SecurityContextHolder.getContext().setAuthentication(authToken);
        } catch (UsernameNotFoundException e) {
            // 탈퇴한 회원의 세션이 남아 있으면 비로그인으로 본다 (#167)
            log.info("회원이 없는 세션이라 비로그인으로 처리");
            return;
        }

        // "로그인 상태 유지"를 고른 세션은 쓰는 동안 늘어난다. 쿠키도 같은 수명으로 다시 준다 (#164)
        Duration extended = refreshTokenRedisService.extendIfRemembered(sessionId);
        if (extended != null) {
            authCookieManager.addCookie(response, AuthCookieManager.SESSION_ID, sessionId, extended);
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
