package org.example.stockradar.feature.auth.service;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.service.WithdrawalIdentityService.SocialCheck;
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OAuth2LoginSuccessHandler implements AuthenticationSuccessHandler {

    /** 탈퇴 화면(WithdrawPage)이 이 쿼리를 보고 확인됐는지 알린다: confirmed, not_linked, expired, failed */
    static final String WITHDRAW_PATH = "/profile/withdraw?social=";

    private final LoginSessionService loginSessionService;
    private final AuthCookieManager authCookieManager;
    private final SocialSignupStore socialSignupStore;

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

        // 탈퇴 전의 본인 확인: 결과만 알리고 로그인은 그대로 둔다 (#366)
        if (attributes.get("withdrawal") instanceof SocialCheck check) {
            authCookieManager.deleteCookie(response, RoutingOAuth2UserService.WITHDRAWAL_COOKIE);
            response.sendRedirect(frontendUrl + WITHDRAW_PATH + check.name().toLowerCase(Locale.ROOT));
            return;
        }

        // 처음 보는 계정이면 아직 회원이 없다. 가입 화면에서 가입한 뒤에 로그인시킨다 (ADR 0033)
        if (attributes.get("signup") instanceof SocialAccount account) {
            String token = socialSignupStore.create(account, RememberLoginRequestResolver.isRemembered(request));
            authCookieManager.addCookie(response, SocialSignupStore.COOKIE, token, SocialSignupStore.TTL);
            response.sendRedirect(frontendUrl + "/signup/social");
            return;
        }

        // 2) 모든 소셜(Google/Discord)에서 "memberId"를 넣어두었으므로
        String memberId = (String) attributes.get("memberId");
        if (memberId == null) {
            response.sendRedirect(frontendUrl + OAuth2LoginFailureHandler.LOGIN_ERROR_PATH);
            return;
        }

        authCookieManager.deleteCookie(response, SocialLinkIntentStore.COOKIE);
        // 내 정보에서 연결을 요청한 경우: 이미 로그인돼 있으므로 쿠키를 새로 주지 않는다 (유지 중인 로그인이 풀리지 않게, #164)
        if (Boolean.TRUE.equals(attributes.get("linking"))) {
            response.sendRedirect(frontendUrl + "/profile?linked=" + attributes.get("provider"));
            return;
        }

        // 3) 세션 ID 발급
        String sessionId = UUID.randomUUID().toString();
        boolean remember = RememberLoginRequestResolver.isRemembered(request);

        // 4) Redis에 SESSION_ID → memberId 저장
        loginSessionService.saveSession(sessionId, memberId, remember);

        // 5) 쿠키 발급 (HttpOnly, Secure, SameSite=Lax)
        authCookieManager.addLoginCookie(response, sessionId, remember);

        // 6) React 홈으로
        response.sendRedirect(frontendUrl + "/");
    }
}
