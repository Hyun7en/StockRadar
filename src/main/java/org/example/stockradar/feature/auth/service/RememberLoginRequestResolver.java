package org.example.stockradar.feature.auth.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

/**
 * 로그인 화면의 "로그인 상태 유지"를 소셜 로그인에도 적용한다 (#164).
 * 화면이 /oauth2/authorization/{id}?remember=true로 시작하면 HTTP 세션에 적어 두고, 제공자 인증이 끝나 돌아왔을 때 꺼낸다.
 * Spring이 진행 중인 인증 요청(state)을 두는 곳과 같아서, 마지막에 시작한 로그인의 값이 쓰인다.
 */
@Component
public class RememberLoginRequestResolver implements OAuth2AuthorizationRequestResolver {

    private static final String REMEMBER = "OAUTH_REMEMBER";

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

    // 소셜 로그인 시작 주소가 아니면 delegate가 null을 준다 (모든 요청이 여기를 지나간다)
    private static OAuth2AuthorizationRequest remember(HttpServletRequest request, OAuth2AuthorizationRequest authorization) {
        if (authorization != null) {
            request.getSession().setAttribute(REMEMBER, "true".equals(request.getParameter("remember")));
        }
        return authorization;
    }
}
