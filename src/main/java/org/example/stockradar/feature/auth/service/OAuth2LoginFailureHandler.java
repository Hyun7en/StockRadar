package org.example.stockradar.feature.auth.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 소셜 로그인 실패(사용자가 동의 취소, 제공자 오류, 이메일이 기존 회원과 겹침, 탈퇴한 지 30일이 안 됨 등) → React 화면에서 안내.
 * 내 정보에서 연결을 요청한 경우는 내 정보 화면으로(#80), 탈퇴 전의 본인 확인은 탈퇴 화면으로(#366) 돌려보낸다
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OAuth2LoginFailureHandler implements AuthenticationFailureHandler {

    /** React LoginPage가 이 쿼리를 보고 실패 안내를 띄운다 */
    static final String LOGIN_ERROR_PATH = "/login?error=oauth";

    private final AuthCookieManager authCookieManager;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        // 오류 코드만 남긴다 (메시지에 제공자 응답이 섞일 수 있음)
        String code = exception instanceof OAuth2AuthenticationException oauth
                ? oauth.getError().getErrorCode() : exception.getClass().getSimpleName();
        log.warn("소셜 로그인 실패: {}", code);
        if (RememberLoginRequestResolver.isForWithdrawal(request)) {
            authCookieManager.deleteCookie(response, RoutingOAuth2UserService.WITHDRAWAL_COOKIE);
            response.sendRedirect(frontendUrl + OAuth2LoginSuccessHandler.WITHDRAW_PATH + "failed");
        } else if (SocialLinkIntentStore.hasIntent(request)) {
            authCookieManager.deleteCookie(response, SocialLinkIntentStore.COOKIE);
            String reason = SocialLoginService.ALREADY_LINKED.equals(code) ? code : "failed";
            response.sendRedirect(frontendUrl + "/profile?link_error=" + reason);
        } else if (SocialLoginService.EMAIL_EXISTS.equals(code)) {
            response.sendRedirect(frontendUrl + "/login?error=" + SocialLoginService.EMAIL_EXISTS);
        } else if (SocialLoginService.REJOIN_BLOCKED.equals(code)) {
            // 돌아온 주소의 error와 error_description도 이 오류로 들어오므로 날짜일 때만 붙인다
            String until = ((OAuth2AuthenticationException) exception).getError().getDescription();
            boolean isDate = until != null && until.matches("\\d{4}-\\d{2}-\\d{2}");
            response.sendRedirect(frontendUrl + "/signup/blocked" + (isDate ? "?until=" + until : ""));
        } else {
            response.sendRedirect(frontendUrl + LOGIN_ERROR_PATH);
        }
    }
}
