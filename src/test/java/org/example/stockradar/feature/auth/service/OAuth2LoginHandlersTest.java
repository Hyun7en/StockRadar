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
    private final OAuth2LoginFailureHandler failure = new OAuth2LoginFailureHandler();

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
}
