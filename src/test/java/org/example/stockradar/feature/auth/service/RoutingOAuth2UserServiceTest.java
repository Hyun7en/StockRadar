package org.example.stockradar.feature.auth.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class RoutingOAuth2UserServiceTest {

    @Test
    void 디스코드는_verified가_true일_때만_인증된_이메일() {
        assertThat(RoutingOAuth2UserService.toProfile("discord", Map.of("id", "d-1", "email", "a@test.com", "verified", true, "username", "a")))
                .isEqualTo(new SocialProfile("discord", "d-1", "a@test.com", true));
        assertThat(RoutingOAuth2UserService.toProfile("discord", Map.of("id", "d-1", "email", "a@test.com", "verified", false)).emailVerified())
                .isFalse();
        assertThat(RoutingOAuth2UserService.toProfile("discord", Map.of("id", "d-1", "email", "a@test.com")).emailVerified())
                .isFalse();
    }

    @Test
    void 구글은_sub과_email_verified를_쓴다() {
        assertThat(RoutingOAuth2UserService.toProfile("google", Map.of("sub", "g-1", "email", "b@test.com", "email_verified", true, "name", "B")))
                .isEqualTo(new SocialProfile("google", "g-1", "b@test.com", true));
        assertThat(RoutingOAuth2UserService.toProfile("google", Map.of("sub", "g-1", "email", "b@test.com")).emailVerified())
                .isFalse();
    }

    /** 구글이 준 정보로 로그인을 끝낸다 */
    private OAuth2User login(SocialLoginService logins) {
        RoutingOAuth2UserService service = new RoutingOAuth2UserService(logins, mock(SocialLinkIntentStore.class));
        OAuth2User google = new DefaultOAuth2User(List.of(), Map.of("sub", "g-1", "email", "b@test.com", "email_verified", true), "sub");
        ReflectionTestUtils.setField(service, "delegate", (OAuth2UserService<OAuth2UserRequest, OAuth2User>) request -> google);
        ClientRegistration registration = CommonOAuth2Provider.GOOGLE.getBuilder("google").clientId("id").clientSecret("secret").build();
        OAuth2AccessToken token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "t", Instant.now(), Instant.now().plusSeconds(60));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        try {
            return service.loadUser(new OAuth2UserRequest(registration, token));
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void 회원이면_아이디를_주고_처음_보는_계정이면_가입할_계정을_준다() {
        SocialLoginService logins = mock(SocialLoginService.class);
        given(logins.resolveMemberId(new SocialProfile("google", "g-1", "b@test.com", true), null)).willReturn("b@test.com", (String) null);

        assertThat(login(logins).getAttributes()).containsEntry("memberId", "b@test.com").doesNotContainKey("signup");
        assertThat(login(logins).getAttributes()).doesNotContainKey("memberId")
                .containsEntry("signup", new SocialAccount("google", "g-1", "b@test.com"));
    }
}
