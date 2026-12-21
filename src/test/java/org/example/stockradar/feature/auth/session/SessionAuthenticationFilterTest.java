package org.example.stockradar.feature.auth.session;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class SessionAuthenticationFilterTest {

    private static final Cookie SESSION = new Cookie("SESSION_ID", "s1");

    private final MemberRepository members = mock(MemberRepository.class);
    private final LoginSessionService sessions = mock(LoginSessionService.class);
    private final AuthCookieManager cookieManager = new AuthCookieManager(false);
    private final SessionAuthenticationFilter filter =
            new SessionAuthenticationFilter(sessions, new CustomUserDetailsService(members), cookieManager);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        given(sessions.getMemberId("s1")).willReturn("me@test.com");
        given(sessions.extendIfRemembered("s1")).willReturn(null); // Mockito 기본값은 Duration.ZERO
        given(members.findByMemberId("me@test.com")).willReturn(new Member("me@test.com", "pw", "나", null, Role.MEMBER));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    /** 이 쿠키로 요청하고, 누구로 처리됐는지 돌려준다 (비로그인이면 null) */
    private String memberOf(Cookie... cookies) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        doFilter(chain, cookies);
        assertThat(chain.getRequest()).as("다음 필터까지 간다").isNotNull();
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? null : authentication.getName();
    }

    private void doFilter(FilterChain chain, Cookie... cookies) throws Exception {
        request.setCookies(cookies);
        filter.doFilter(request, response, chain);
    }

    @Test
    void 세션이_살아_있으면_로그인으로_본다() throws Exception {
        assertThat(memberOf(SESSION)).isEqualTo("me@test.com");
        assertThat(response.getCookies()).as("늘릴 때가 아니면 쿠키를 다시 주지 않는다").isEmpty();
    }

    @Test
    void 세션_쿠키가_없으면_저장소를_보지_않고_비로그인이다() throws Exception {
        assertThat(memberOf(new Cookie("OTHER", "x"))).isNull();
        verifyNoInteractions(sessions);
    }

    @Test
    void 세션이_끝났으면_비로그인이다() throws Exception {
        assertThat(memberOf(new Cookie("SESSION_ID", "gone"))).isNull();
        assertThat(request.getAttribute(SessionAuthenticationFilter.SESSION_UNKNOWN)).isNull();
    }

    @Test
    void 탈퇴한_회원의_세션이_남아_있으면_비로그인이고_늘리지_않는다() throws Exception {
        given(members.findByMemberId("me@test.com")).willReturn(null);

        assertThat(memberOf(SESSION)).isNull();
        verify(sessions, never()).extendIfRemembered(any());
    }

    @Test
    void 유지_기간이_늘어나면_쿠키도_같은_수명으로_다시_준다() throws Exception {
        given(sessions.extendIfRemembered("s1")).willReturn(Duration.ofDays(14));

        assertThat(memberOf(SESSION)).isEqualTo("me@test.com");
        assertThat(response.getCookie("SESSION_ID").getValue()).isEqualTo("s1");
        assertThat(response.getCookie("SESSION_ID").getMaxAge()).isEqualTo(14 * 24 * 60 * 60);
    }

    @Test
    void 유지_기간이_늘어나는_요청으로_로그아웃해도_쿠키가_지워진다() throws Exception {
        given(sessions.extendIfRemembered("s1")).willReturn(Duration.ofDays(14));

        doFilter((req, res) -> cookieManager.deleteCookie((HttpServletResponse) res, "SESSION_ID"), SESSION);

        // 이름이 같으면 브라우저는 나중에 온 쿠키를 쓴다. 늘린 쿠키가 삭제보다 먼저 실려야 한다
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE)).hasSize(2);
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE).get(1)).startsWith("SESSION_ID=;").contains("Max-Age=0");
    }

    @Test
    void Redis가_멈추면_비로그인으로_이어_가고_확인하지_못했다고_남긴다() throws Exception {
        given(sessions.getMemberId("s1")).willThrow(new RedisConnectionFailureException("연결 실패"));

        assertThat(memberOf(SESSION)).isNull();
        assertThat(request.getAttribute(SessionAuthenticationFilter.SESSION_UNKNOWN)).isEqualTo(true);
    }
}
