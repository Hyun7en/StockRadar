package org.example.stockradar.feature.auth.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** 소셜 로그인 실패(사용자가 동의 취소, 제공자 오류 등) → React 로그인 화면에서 안내 */
@Slf4j
@Component
public class OAuth2LoginFailureHandler implements AuthenticationFailureHandler {

    /** React LoginPage가 이 쿼리를 보고 실패 안내를 띄운다 */
    static final String LOGIN_ERROR_PATH = "/login?error=oauth";

    @Value("${app.frontend-url}")
    private String frontendUrl;

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        // 오류 코드만 남긴다 (메시지에 제공자 응답이 섞일 수 있음)
        String code = exception instanceof OAuth2AuthenticationException oauth
                ? oauth.getError().getErrorCode() : exception.getClass().getSimpleName();
        log.warn("소셜 로그인 실패: {}", code);
        response.sendRedirect(frontendUrl + LOGIN_ERROR_PATH);
    }
}
