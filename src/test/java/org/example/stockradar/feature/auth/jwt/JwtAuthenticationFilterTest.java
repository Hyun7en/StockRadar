package org.example.stockradar.feature.auth.jwt;

import jakarta.servlet.http.Cookie;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class JwtAuthenticationFilterTest {

    private final JwtTokenProvider tokens = mock(JwtTokenProvider.class);
    private final MemberRepository members = mock(MemberRepository.class);
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(tokens, new CustomUserDetailsService(members));

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    /** 서명이 맞는 토큰으로 요청한다. 다음 필터까지 갔는지 돌려준다 */
    private boolean request() throws Exception {
        given(tokens.validateToken("token")).willReturn(true);
        given(tokens.getMemberIdFromToken("token")).willReturn("me@test.com");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("ACCESS_TOKEN", "token"));
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return chain.getRequest() != null;
    }

    @Test
    void 회원의_토큰이면_로그인으로_본다() throws Exception {
        given(members.findByMemberId("me@test.com")).willReturn(new Member("me@test.com", "pw", "나", null, Role.MEMBER));

        assertThat(request()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo("me@test.com");
    }

    @Test
    void 탈퇴한_회원의_토큰이_남아_있으면_비로그인으로_본다() throws Exception {
        assertThat(request()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
