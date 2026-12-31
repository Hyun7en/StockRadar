package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

class OAuth2LoginHandlersTest {

    private final LoginSessionService sessions = mock(LoginSessionService.class);
    private final SocialSignupStore signups = mock(SocialSignupStore.class);
    private final OAuth2LoginSuccessHandler success =
            new OAuth2LoginSuccessHandler(sessions, new AuthCookieManager(false), signups);
    private final OAuth2LoginFailureHandler failure = new OAuth2LoginFailureHandler(new AuthCookieManager(false));

    {
        ReflectionTestUtils.setField(success, "frontendUrl", "http://front.test");
        ReflectionTestUtils.setField(failure, "frontendUrl", "http://front.test");
    }

    private TestingAuthenticationToken socialLogin(Map<String, Object> attributes) {
        OAuth2User user = new DefaultOAuth2User(List.of(), attributes, "id");
        return new TestingAuthenticationToken(user, null);
    }

    @Test
    void 성공하면_쿠키를_굽고_React_홈으로() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        success.onAuthenticationSuccess(new MockHttpServletRequest(), response,
                socialLogin(Map.of("id", "n-1", "memberId", "me@test.com")));

        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/");
        assertThat(response.getHeaders("Set-Cookie"))
                .anyMatch(c -> c.startsWith("SESSION_ID=") && c.contains("HttpOnly")
                        && !c.contains("Max-Age")); // 브라우저를 닫으면 지워진다 (#164)
        verify(sessions).saveSession(anyString(), eq("me@test.com"), eq(false));
    }

    @Test
    void 로그인_상태_유지를_고르고_시작했으면_14일_쿠키를_준다() throws Exception {
        RememberLoginRequestResolver resolver = new RememberLoginRequestResolver(new InMemoryClientRegistrationRepository(
                CommonOAuth2Provider.GOOGLE.getBuilder("google").clientId("id").clientSecret("secret").build()));
        MockHttpServletRequest start = new MockHttpServletRequest("GET", "/oauth2/authorization/google");
        start.setServletPath("/oauth2/authorization/google");
        start.setParameter("remember", "true");
        assertThat(resolver.resolve(start)).isNotNull();

        // 콜백은 같은 브라우저(같은 HTTP 세션)로 돌아온다
        MockHttpServletRequest callback = new MockHttpServletRequest();
        callback.setSession(start.getSession());
        MockHttpServletResponse response = new MockHttpServletResponse();
        success.onAuthenticationSuccess(callback, response, socialLogin(Map.of("id", "g-1", "memberId", "me@test.com")));

        assertThat(response.getHeaders("Set-Cookie")).anyMatch(c -> c.startsWith("SESSION_ID=") && c.contains("Max-Age=1209600;"));
        verify(sessions).saveSession(anyString(), eq("me@test.com"), eq(true));

        // 체크를 끄고 다시 시작하면 앞선 선택이 남지 않는다
        start.removeParameter("remember");
        resolver.resolve(start);
        assertThat(RememberLoginRequestResolver.isRemembered(callback)).isFalse();
    }

    /** ?for=withdraw로 시작한 요청과 같은 브라우저의 콜백 */
    private MockHttpServletRequest backFromWithdrawal() {
        MockHttpServletRequest callback = new MockHttpServletRequest();
        callback.getSession().setAttribute("OAUTH_FOR_WITHDRAWAL", true);
        return callback;
    }

    @Test
    void 탈퇴_본인_확인으로_시작하면_다시_묻게_하고_다음_로그인에는_남지_않는다() {
        RememberLoginRequestResolver resolver = new RememberLoginRequestResolver(new InMemoryClientRegistrationRepository(
                CommonOAuth2Provider.GOOGLE.getBuilder("google").clientId("id").clientSecret("secret").build(),
                CommonOAuth2Provider.GOOGLE.getBuilder("discord").clientId("id").clientSecret("secret").build()));
        for (Map.Entry<String, String> prompt : Map.of("google", "select_account", "discord", "consent").entrySet()) {
            MockHttpServletRequest start = new MockHttpServletRequest("GET", "/oauth2/authorization/" + prompt.getKey());
            start.setServletPath("/oauth2/authorization/" + prompt.getKey());
            start.setParameter("for", "withdraw");
            assertThat(resolver.resolve(start).getAuthorizationRequestUri()).contains("prompt=" + prompt.getValue());
            assertThat(RememberLoginRequestResolver.isForWithdrawal(start)).isTrue();

            start.removeParameter("for");
            assertThat(resolver.resolve(start).getAuthorizationRequestUri()).doesNotContain("prompt=");
            assertThat(RememberLoginRequestResolver.isForWithdrawal(start)).isFalse();
        }
    }

    @Test
    void 탈퇴_본인_확인을_마치면_로그인과_가입_없이_탈퇴_화면으로_결과만_알린다() throws Exception {
        for (WithdrawalIdentityService.SocialCheck check : WithdrawalIdentityService.SocialCheck.values()) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            success.onAuthenticationSuccess(backFromWithdrawal(), response, socialLogin(Map.of("id", "g-1", "provider", "google", "withdrawal", check)));

            assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/profile/withdraw?social=" + check.name().toLowerCase());
            assertThat(response.getHeaders("Set-Cookie")).singleElement().asString().startsWith("OAUTH_WITHDRAW=;").contains("Max-Age=0");
        }
        verifyNoInteractions(sessions, signups);
    }

    @Test
    void 탈퇴_본인_확인을_취소하면_탈퇴_화면으로_돌아간다() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        failure.onAuthenticationFailure(backFromWithdrawal(), response, new OAuth2AuthenticationException(new OAuth2Error("access_denied")));

        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/profile/withdraw?social=failed");
        assertThat(response.getHeaders("Set-Cookie")).singleElement().asString().startsWith("OAUTH_WITHDRAW=;");
    }

    @Test
    void 처음_보는_계정이면_로그인시키지_않고_가입_화면으로_보낸다() throws Exception {
        SocialAccount account = new SocialAccount("google", "g-1", "new@test.com");
        given(signups.create(account, true)).willReturn("token-1");
        MockHttpServletRequest callback = new MockHttpServletRequest();
        callback.getSession().setAttribute("OAUTH_REMEMBER", true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        success.onAuthenticationSuccess(callback, response, socialLogin(Map.of("id", "g-1", "provider", "google", "signup", account)));

        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/signup/social");
        assertThat(response.getHeaders("Set-Cookie")).singleElement().asString()
                .startsWith("SOCIAL_SIGNUP=token-1;").contains("HttpOnly", "SameSite=Lax", "Max-Age=600;");
        verifyNoInteractions(sessions);
    }

    @Test
    void 회원_아이디가_없으면_쿠키_없이_React_로그인_화면으로() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        success.onAuthenticationSuccess(new MockHttpServletRequest(), response, socialLogin(Map.of("id", "n-1")));

        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/login?error=oauth");
        assertThat(response.getHeaders("Set-Cookie")).isEmpty();
        verifyNoInteractions(sessions);
    }

    @Test
    void 실패하면_React_로그인_화면으로() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        failure.onAuthenticationFailure(new MockHttpServletRequest(), response,
                new OAuth2AuthenticationException(new OAuth2Error("access_denied")));
        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/login?error=oauth");

        MockHttpServletResponse other = new MockHttpServletResponse();
        failure.onAuthenticationFailure(new MockHttpServletRequest(), other, new BadCredentialsException("x"));
        assertThat(other.getRedirectedUrl()).isEqualTo("http://front.test/login?error=oauth");
    }

    @Test
    void 내_정보에서_연결했으면_로그인_쿠키는_그대로_두고_내_정보로() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        success.onAuthenticationSuccess(new MockHttpServletRequest(), response,
                socialLogin(Map.of("id", "d-1", "memberId", "me@test.com", "provider", "discord", "linking", true)));

        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/profile?linked=discord");
        // 새 로그인 쿠키를 주면 유지 중인 로그인이 풀린다 (#164)
        assertThat(response.getHeaders("Set-Cookie")).singleElement().asString().startsWith("OAUTH_LINK=;").contains("Max-Age=0");
        verifyNoInteractions(sessions);
    }

    @Test
    void 이메일이_기존_회원과_겹치면_로그인_화면에서_안내() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        failure.onAuthenticationFailure(new MockHttpServletRequest(), response,
                new OAuth2AuthenticationException(new OAuth2Error(SocialLoginService.EMAIL_EXISTS)));
        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/login?error=email_exists");
    }

    @Test
    void 탈퇴한_지_30일이_안_된_계정이면_다시_가입할_수_있는_날과_함께_안내_화면으로() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        failure.onAuthenticationFailure(new MockHttpServletRequest(), response,
                new OAuth2AuthenticationException(new OAuth2Error(SocialLoginService.REJOIN_BLOCKED, "2027-01-30", null)));
        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/signup/blocked?until=2027-01-30");
    }

    @Test
    void 돌아오는_주소의_오류_설명이_날짜가_아니면_붙이지_않는다() throws Exception {
        // 스프링은 돌아온 주소의 error와 error_description을 그대로 넣어 준다 (#367)
        MockHttpServletResponse response = new MockHttpServletResponse();
        failure.onAuthenticationFailure(new MockHttpServletRequest(), response,
                new OAuth2AuthenticationException(new OAuth2Error(SocialLoginService.REJOIN_BLOCKED, "2027-01-30&x=1", null)));
        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/signup/blocked");
    }

    @Test
    void 연결_중_실패하면_내_정보로_돌아가_이유를_알린다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new jakarta.servlet.http.Cookie("OAUTH_LINK", "t"));

        MockHttpServletResponse linked = new MockHttpServletResponse();
        failure.onAuthenticationFailure(request, linked,
                new OAuth2AuthenticationException(new OAuth2Error(SocialLoginService.ALREADY_LINKED)));
        assertThat(linked.getRedirectedUrl()).isEqualTo("http://front.test/profile?link_error=already_linked");
        assertThat(linked.getHeaders("Set-Cookie")).anyMatch(c -> c.startsWith("OAUTH_LINK=;"));

        MockHttpServletResponse denied = new MockHttpServletResponse();
        failure.onAuthenticationFailure(request, denied, new OAuth2AuthenticationException(new OAuth2Error("access_denied")));
        assertThat(denied.getRedirectedUrl()).isEqualTo("http://front.test/profile?link_error=failed");
    }
}
