package org.example.stockradar.feature.auth.service;

import jakarta.servlet.http.Cookie;
import org.example.stockradar.feature.auth.service.WithdrawalIdentityService.SocialCheck;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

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
        return login(logins, mock(SocialLinkIntentStore.class), mock(WithdrawalIdentityService.class), new MockHttpServletRequest());
    }

    private OAuth2User login(SocialLoginService logins, SocialLinkIntentStore links, WithdrawalIdentityService identity, MockHttpServletRequest callback) {
        RoutingOAuth2UserService service = new RoutingOAuth2UserService(logins, links, identity);
        OAuth2User google = new DefaultOAuth2User(List.of(), Map.of("sub", "g-1", "email", "b@test.com", "email_verified", true), "sub");
        ReflectionTestUtils.setField(service, "delegate", (OAuth2UserService<OAuth2UserRequest, OAuth2User>) request -> google);
        ClientRegistration registration = CommonOAuth2Provider.GOOGLE.getBuilder("google").clientId("id").clientSecret("secret").build();
        OAuth2AccessToken token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "t", Instant.now(), Instant.now().plusSeconds(60));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(callback));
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

    @Test
    void 탈퇴_본인_확인이면_회원을_찾거나_만들거나_연결하지_않는다() {
        SocialLoginService logins = mock(SocialLoginService.class);
        SocialLinkIntentStore links = mock(SocialLinkIntentStore.class);
        WithdrawalIdentityService identity = mock(WithdrawalIdentityService.class);
        SocialProfile google = new SocialProfile("google", "g-1", "b@test.com", true);
        given(identity.confirmSocial("t-1", google)).willReturn(SocialCheck.CONFIRMED);
        given(identity.confirmSocial(null, google)).willReturn(SocialCheck.EXPIRED);
        MockHttpServletRequest callback = new MockHttpServletRequest();
        callback.getSession().setAttribute("OAUTH_FOR_WITHDRAWAL", true);

        // 확인 쿠키가 먼저 끝났어도 보통 로그인으로 넘어가지 않는다
        assertThat(login(logins, links, identity, callback).getAttributes()).containsEntry("withdrawal", SocialCheck.EXPIRED);
        callback.setCookies(new Cookie("OAUTH_WITHDRAW", "t-1"), new Cookie("OAUTH_LINK", "link"));
        assertThat(login(logins, links, identity, callback).getAttributes()).containsEntry("withdrawal", SocialCheck.CONFIRMED)
                .doesNotContainKeys("memberId", "signup");
        verifyNoInteractions(logins, links);

        // 다녀오는 사이 탈퇴한 회원이면 실패 핸들러로 간다
        given(identity.confirmSocial("t-1", google)).willThrow(new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
        assertThatThrownBy(() -> login(logins, links, identity, callback)).isInstanceOf(OAuth2AuthenticationException.class);
    }

    @Test
    void 탈퇴_본인_확인의_쿠키가_남아_있어도_보통_로그인은_그대로다() {
        SocialLoginService logins = mock(SocialLoginService.class);
        WithdrawalIdentityService identity = mock(WithdrawalIdentityService.class);
        given(logins.resolveMemberId(new SocialProfile("google", "g-1", "b@test.com", true), null)).willReturn("b@test.com");
        MockHttpServletRequest callback = new MockHttpServletRequest();
        callback.setCookies(new Cookie("OAUTH_WITHDRAW", "t-1"));

        assertThat(login(logins, mock(SocialLinkIntentStore.class), identity, callback).getAttributes()).containsEntry("memberId", "b@test.com");
        verifyNoInteractions(identity);
    }
}
