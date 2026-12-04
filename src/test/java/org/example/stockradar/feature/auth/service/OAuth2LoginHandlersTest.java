package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.jwt.AuthCookieManager;
import org.example.stockradar.feature.auth.jwt.JwtTokenProvider;
import org.example.stockradar.feature.auth.jwt.RefreshTokenRedisService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

class OAuth2LoginHandlersTest {

    private final JwtTokenProvider jwt = mock(JwtTokenProvider.class);
    private final RefreshTokenRedisService sessions = mock(RefreshTokenRedisService.class);
    private final OAuth2LoginSuccessHandler success =
            new OAuth2LoginSuccessHandler(jwt, sessions, new AuthCookieManager(false));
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
        given(jwt.generateAccessToken("me@test.com")).willReturn("access");
        given(jwt.getAccessTokenValidity()).willReturn(60_000L);
        given(jwt.getRefreshTokenValidity()).willReturn(600_000L);
        MockHttpServletResponse response = new MockHttpServletResponse();

        success.onAuthenticationSuccess(new MockHttpServletRequest(), response,
                socialLogin(Map.of("id", "n-1", "memberId", "me@test.com")));

        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/");
        assertThat(response.getHeaders("Set-Cookie"))
                .anyMatch(c -> c.startsWith("ACCESS_TOKEN=access") && c.contains("HttpOnly"))
                .anyMatch(c -> c.startsWith("SESSION_ID="));
        verify(sessions).saveSession(anyString(), eq("me@test.com"), anyLong());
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
    void 내_정보에서_연결했으면_연결_쿠키를_지우고_내_정보로() throws Exception {
        given(jwt.generateAccessToken("me@test.com")).willReturn("access");
        MockHttpServletResponse response = new MockHttpServletResponse();

        success.onAuthenticationSuccess(new MockHttpServletRequest(), response,
                socialLogin(Map.of("id", "d-1", "memberId", "me@test.com", "provider", "discord", "linking", true)));

        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/profile?linked=discord");
        assertThat(response.getHeaders("Set-Cookie")).anyMatch(c -> c.startsWith("OAUTH_LINK=;") && c.contains("Max-Age=0"));
    }

    @Test
    void 이메일이_기존_회원과_겹치면_로그인_화면에서_안내() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        failure.onAuthenticationFailure(new MockHttpServletRequest(), response,
                new OAuth2AuthenticationException(new OAuth2Error(SocialLoginService.EMAIL_EXISTS)));
        assertThat(response.getRedirectedUrl()).isEqualTo("http://front.test/login?error=email_exists");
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
