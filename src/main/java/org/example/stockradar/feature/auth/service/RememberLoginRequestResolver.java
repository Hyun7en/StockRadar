package org.example.stockradar.feature.auth.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 소셜 로그인을 시작할 때 고른 것을 돌아왔을 때 알 수 있게 한다.
 * 로그인 화면의 "로그인 상태 유지"를 소셜 로그인에도 적용한다 (#164).
 * 화면이 /oauth2/authorization/{id}?remember=true로 시작하면 HTTP 세션에 적어 두고, 제공자 인증이 끝나 돌아왔을 때 꺼낸다.
 * ?for=withdraw로 시작하면 탈퇴하기 전의 본인 확인이다 (#366). 로그인도 가입도 하지 않고 확인만 한다.
 * Spring이 진행 중인 인증 요청(state)을 두는 곳과 같아서, 마지막에 시작한 로그인의 값이 쓰인다.
 */
@Component
public class RememberLoginRequestResolver implements OAuth2AuthorizationRequestResolver {

    private static final String REMEMBER = "OAUTH_REMEMBER";
    private static final String FOR_WITHDRAWAL = "OAUTH_FOR_WITHDRAWAL";
    /** 탈퇴 전의 본인 확인을 시작하는 주소의 끝 */
    public static final String WITHDRAWAL_QUERY = "?for=withdraw";

    /**
     * 이미 로그인해 둔 소셜 계정으로 아무것도 묻지 않고 돌아오지 않게 하는 값.
     * 두 제공자 모두 비밀번호를 다시 묻게 하는 값은 문서에 없다. 구글은 계정 고르기, 디스코드는 동의 화면까지다
     */
    private static final Map<String, String> ASK_AGAIN = Map.of("google", "select_account", "discord", "consent");

    private final OAuth2AuthorizationRequestResolver delegate;

    public RememberLoginRequestResolver(ClientRegistrationRepository registrations) {
        this.delegate = new DefaultOAuth2AuthorizationRequestResolver(registrations,
                OAuth2AuthorizationRequestRedirectFilter.DEFAULT_AUTHORIZATION_REQUEST_BASE_URI);
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        return remember(request, delegate.resolve(request));
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String clientRegistrationId) {
        return remember(request, delegate.resolve(request, clientRegistrationId));
    }

    /** 소셜 로그인을 시작할 때 유지를 골랐는지 (한 번만 쓸 수 있음) */
    static boolean isRemembered(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) return false;
        boolean remember = Boolean.TRUE.equals(session.getAttribute(REMEMBER));
        session.removeAttribute(REMEMBER);
        return remember;
    }

    /** 탈퇴 전의 본인 확인으로 시작했는지. 처리하는 동안 여러 번 보고, 다음에 시작할 때 새로 적는다 */
    static boolean isForWithdrawal(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session != null && Boolean.TRUE.equals(session.getAttribute(FOR_WITHDRAWAL));
    }

    // 소셜 로그인 시작 주소가 아니면 delegate가 null을 준다 (모든 요청이 여기를 지나간다)
    private static OAuth2AuthorizationRequest remember(HttpServletRequest request, OAuth2AuthorizationRequest authorization) {
        if (authorization == null) {
            return null;
        }
        boolean forWithdrawal = "withdraw".equals(request.getParameter("for"));
        request.getSession().setAttribute(REMEMBER, "true".equals(request.getParameter("remember")));
        request.getSession().setAttribute(FOR_WITHDRAWAL, forWithdrawal);
        if (!forWithdrawal) {
            return authorization;
        }
        String provider = authorization.getAttribute(OAuth2ParameterNames.REGISTRATION_ID);
        return OAuth2AuthorizationRequest.from(authorization)
                .additionalParameters(parameters -> parameters.put("prompt", ASK_AGAIN.get(provider)))
                .build();
    }
}
