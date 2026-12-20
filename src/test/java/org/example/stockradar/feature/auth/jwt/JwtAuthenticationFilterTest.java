package org.example.stockradar.feature.auth.jwt;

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
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class JwtAuthenticationFilterTest {

    private static final Cookie VALID = new Cookie("ACCESS_TOKEN", "token");
    private static final Cookie EXPIRED = new Cookie("ACCESS_TOKEN", "expired");
    private static final Cookie SESSION = new Cookie("SESSION_ID", "s1");

    private final JwtTokenProvider tokens = mock(JwtTokenProvider.class);
    private final MemberRepository members = mock(MemberRepository.class);
    private final RefreshTokenRedisService sessions = mock(RefreshTokenRedisService.class);
    private final AuthCookieManager cookieManager = new AuthCookieManager(false);
    private final JwtAuthenticationFilter filter =
            new JwtAuthenticationFilter(tokens, new CustomUserDetailsService(members), sessions, cookieManager);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        given(tokens.validateToken("token")).willReturn(true);
        given(tokens.getMemberIdFromToken("token")).willReturn("me@test.com");
        given(tokens.generateAccessToken("me@test.com")).willReturn("renewed");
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
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(cookies);
        filter.doFilter(request, response, chain);
    }

    @Test
    void 토큰이_유효하면_세션을_보지_않고_로그인으로_본다() throws Exception {
        assertThat(memberOf(VALID, SESSION)).isEqualTo("me@test.com");
        verifyNoInteractions(sessions);
        assertThat(response.getCookies()).isEmpty();
    }

    @Test
    void 탈퇴한_회원의_토큰이_남아_있으면_비로그인으로_본다() throws Exception {
        given(members.findByMemberId("me@test.com")).willReturn(null);

        assertThat(memberOf(VALID)).isNull();
    }

    @Test
    void 토큰이_만료돼도_세션이_살아_있으면_이_요청부터_로그인이고_새_토큰을_준다() throws Exception {
        given(sessions.getMemberId("s1")).willReturn("me@test.com");

        assertThat(memberOf(EXPIRED, SESSION)).isEqualTo("me@test.com");
        assertThat(response.getCookie("ACCESS_TOKEN").getValue()).isEqualTo("renewed");
        assertThat(response.getCookie("ACCESS_TOKEN").getMaxAge()).isEqualTo(-1); // 브라우저를 닫으면 지워진다
        assertThat(response.getCookie("SESSION_ID")).as("유지를 고르지 않은 세션은 늘리지 않는다 (#164)").isNull();
    }

    @Test
    void 브라우저를_다시_열어_세션_쿠키만_남았어도_로그인이고_유지_기간이_늘어난다() throws Exception {
        given(sessions.getMemberId("s1")).willReturn("me@test.com");
        given(sessions.extendIfRemembered("s1")).willReturn(Duration.ofDays(14));

        assertThat(memberOf(SESSION)).isEqualTo("me@test.com");
        assertThat(response.getCookie("ACCESS_TOKEN").getValue()).isEqualTo("renewed");
        assertThat(response.getCookie("SESSION_ID").getValue()).isEqualTo("s1");
        assertThat(response.getCookie("SESSION_ID").getMaxAge()).isEqualTo(14 * 24 * 60 * 60);
    }

    @Test
    void 세션도_끝났으면_비로그인이다() throws Exception {
        assertThat(memberOf(EXPIRED, SESSION)).isNull();
        assertThat(response.getCookies()).isEmpty();
    }

    @Test
    void 탈퇴한_회원의_세션이면_토큰을_주지_않는다() throws Exception {
        given(sessions.getMemberId("s1")).willReturn("me@test.com");
        given(members.findByMemberId("me@test.com")).willReturn(null);

        assertThat(memberOf(EXPIRED, SESSION)).isNull();
        assertThat(response.getCookies()).isEmpty();
    }

    @Test
    void Redis가_멈춰도_비로그인으로_이어_간다() throws Exception {
        given(sessions.getMemberId("s1")).willThrow(new RedisConnectionFailureException("연결 실패"));

        assertThat(memberOf(EXPIRED, SESSION)).isNull();
    }

    @Test
    void 토큰이_만료된_채_로그아웃해도_쿠키가_지워진다() throws Exception {
        given(sessions.getMemberId("s1")).willReturn("me@test.com");

        doFilter((req, res) -> cookieManager.deleteCookie((HttpServletResponse) res, "ACCESS_TOKEN"), EXPIRED, SESSION);

        // 이름이 같으면 브라우저는 나중에 온 쿠키를 쓴다. 새 토큰이 삭제보다 먼저 실려야 한다
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE)).hasSize(2);
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE).get(1)).startsWith("ACCESS_TOKEN=;").contains("Max-Age=0");
    }
}
