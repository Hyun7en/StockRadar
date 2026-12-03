package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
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

import java.util.List;
import java.util.Map;

/**
 * 소셜 로그인 사용자 정보 → 회원 아이디.
 * 제공자별로 고유 ID·이메일·이메일 인증 여부를 꺼내고, 어느 회원인지는 SocialLoginService가 정한다 (#80).
 * 결과 속성: memberId(로그인시킬 회원), provider, linking(내 정보에서 연결을 요청했는지)
 */
@Service
@RequiredArgsConstructor
public class RoutingOAuth2UserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    private final SocialLoginService socialLoginService;
    private final SocialLinkIntentStore linkIntentStore;
    private OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate = new DefaultOAuth2UserService();

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        String provider = userRequest.getClientRegistration().getRegistrationId();
        SocialProfile profile = toProfile(provider, delegate.loadUser(userRequest).getAttributes());

        String linkingMemberId = linkIntentStore.consume(
                ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest());
        String memberId = socialLoginService.resolveMemberId(profile, linkingMemberId);

        return new DefaultOAuth2User(
                List.of(() -> "ROLE_MEMBER"),
                Map.of("memberId", memberId, "provider", provider, "linking", linkingMemberId != null),
                "memberId");
    }

    @SuppressWarnings("unchecked")
    static SocialProfile toProfile(String provider, Map<String, Object> attributes) {
        return switch (provider) {
            // Discord: verified = 이메일 인증 여부 (scope: identify email)
            case "discord" -> new SocialProfile(provider, (String) attributes.get("id"), (String) attributes.get("email"),
                    Boolean.TRUE.equals(attributes.get("verified")), (String) attributes.get("username"));
            // Google: sub = 고유 ID, email_verified = 이메일 인증 여부
            case "google" -> new SocialProfile(provider, (String) attributes.get("sub"), (String) attributes.get("email"),
                    Boolean.TRUE.equals(attributes.get("email_verified")), (String) attributes.get("name"));
            // 네이버: 응답이 response 아래에 있다. 인증 여부 필드가 없고, 네이버 계정 이메일은 네이버가 확인한 주소로 본다
            case "naver" -> {
                Map<String, Object> response = (Map<String, Object>) attributes.get("response");
                if (response == null) {
                    throw new OAuth2AuthenticationException(new OAuth2Error("invalid_response"), "Naver response is null");
                }
                String email = (String) response.get("email");
                yield new SocialProfile(provider, (String) response.get("id"), email, email != null, (String) response.get("name"));
            }
            default -> throw new OAuth2AuthenticationException(new OAuth2Error("unsupported_registration_id"),
                    "Unsupported OAuth2 provider: " + provider);
        };
    }
}
