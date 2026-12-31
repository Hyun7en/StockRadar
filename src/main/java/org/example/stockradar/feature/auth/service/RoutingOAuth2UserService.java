package org.example.stockradar.feature.auth.service;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.service.WithdrawalIdentityService.SocialCheck;
import org.example.stockradar.global.exception.BusinessException;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.util.WebUtils;

import java.util.List;
import java.util.Map;

/**
 * 소셜 로그인 사용자 정보 → 회원 아이디.
 * 제공자별로 고유 ID·이메일·이메일 인증 여부를 꺼내고, 어느 회원인지는 SocialLoginService가 정한다 (#80).
 * 결과 속성: memberId(로그인시킬 회원), provider, linking(내 정보에서 연결을 요청했는지).
 * 처음 보는 계정이면 memberId 대신 signup(가입할 SocialAccount)을 준다 (ADR 0033).
 * 탈퇴 전의 본인 확인이면 회원을 찾거나 만들거나 연결하지 않고, 확인한 결과(withdrawal)만 준다 (#366)
 */
@Service
@RequiredArgsConstructor
public class RoutingOAuth2UserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    /** 탈퇴 전의 본인 확인을 시작한 회원을 찾는 토큰 */
    public static final String WITHDRAWAL_COOKIE = "OAUTH_WITHDRAW";

    private final SocialLoginService socialLoginService;
    private final SocialLinkIntentStore linkIntentStore;
    private final WithdrawalIdentityService withdrawalIdentityService;
    private OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate = new DefaultOAuth2UserService();

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        String provider = userRequest.getClientRegistration().getRegistrationId();
        SocialProfile profile = toProfile(provider, delegate.loadUser(userRequest).getAttributes());

        HttpServletRequest request = ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest();
        if (RememberLoginRequestResolver.isForWithdrawal(request)) {
            Cookie token = WebUtils.getCookie(request, WITHDRAWAL_COOKIE);
            try {
                SocialCheck result = withdrawalIdentityService.confirmSocial(token == null ? null : token.getValue(), profile);
                return new DefaultOAuth2User(List.of(), Map.of("provider", provider, "withdrawal", result), "provider");
            } catch (BusinessException e) { // 다녀오는 사이 탈퇴했거나 비밀번호를 만들었다. 이렇게 던져야 실패 핸들러로 간다
                throw new OAuth2AuthenticationException(new OAuth2Error("withdrawal_check_failed"), e);
            }
        }

        String linkingMemberId = linkIntentStore.consume(request);
        String memberId = socialLoginService.resolveMemberId(profile, linkingMemberId);

        if (memberId == null) {
            return new DefaultOAuth2User(List.of(), Map.of("provider", provider, "signup", SocialAccount.of(profile)), "provider");
        }

        return new DefaultOAuth2User(
                List.of(() -> "ROLE_MEMBER"),
                Map.of("memberId", memberId, "provider", provider, "linking", linkingMemberId != null),
                "memberId");
    }

    static SocialProfile toProfile(String provider, Map<String, Object> attributes) {
        return switch (provider) {
            // Discord: verified = 이메일 인증 여부 (scope: identify email)
            case "discord" -> new SocialProfile(provider, (String) attributes.get("id"), (String) attributes.get("email"),
                    Boolean.TRUE.equals(attributes.get("verified")));
            // Google: sub = 고유 ID, email_verified = 이메일 인증 여부
            case "google" -> new SocialProfile(provider, (String) attributes.get("sub"), (String) attributes.get("email"),
                    Boolean.TRUE.equals(attributes.get("email_verified")));
            default -> throw new OAuth2AuthenticationException(new OAuth2Error("unsupported_registration_id"),
                    "Unsupported OAuth2 provider: " + provider);
        };
    }
}
