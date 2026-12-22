package org.example.stockradar.config;

import jakarta.servlet.http.Cookie;
import org.example.stockradar.feature.auth.controller.AuthApiController;
import org.example.stockradar.feature.auth.controller.MemberApiController;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.AuthService;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.auth.service.EmailVerificationService;
import org.example.stockradar.feature.auth.service.MemberService;
import org.example.stockradar.feature.auth.service.MemberWithdrawalService;
import org.example.stockradar.feature.auth.service.OAuth2LoginFailureHandler;
import org.example.stockradar.feature.auth.service.OAuth2LoginSuccessHandler;
import org.example.stockradar.feature.auth.service.PhoneVerificationService;
import org.example.stockradar.feature.auth.service.RememberLoginRequestResolver;
import org.example.stockradar.feature.auth.service.RoutingOAuth2UserService;
import org.example.stockradar.feature.auth.service.SocialLinkIntentStore;
import org.example.stockradar.feature.board.controller.BoardAdminController;
import org.example.stockradar.feature.board.controller.BoardApiController;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.feature.board.service.CommentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 세션 쿠키가 실제 보안 필터를 지나 어떻게 처리되는지 확인한다 (ADR 0019) */
@WebMvcTest(controllers = {AuthApiController.class, MemberApiController.class, BoardApiController.class, BoardAdminController.class}, properties = {
        // 소셜 로그인 설정 검증만 통과시키는 값 (실제 로그인은 하지 않는다)
        "spring.security.oauth2.client.registration.naver.client-id=test",
        "spring.security.oauth2.client.registration.google.client-id=test",
        "spring.security.oauth2.client.registration.discord.client-id=test",
})
@Import({SecurityConfig.class, AuthCookieManager.class, CustomUserDetailsService.class, RememberLoginRequestResolver.class})
@MockitoBean(types = {
        AuthService.class,
        EmailVerificationService.class,
        MemberService.class,
        MemberWithdrawalService.class,
        OAuth2LoginFailureHandler.class,
        OAuth2LoginSuccessHandler.class,
        PhoneVerificationService.class,
        RoutingOAuth2UserService.class,
        SocialLinkIntentStore.class,
})
class SecurityConfigTest {

    private static final Cookie SESSION = new Cookie("SESSION_ID", "s1");

    @Autowired
    MockMvc mockMvc;
    @MockitoBean
    LoginSessionService sessions;
    @MockitoBean
    MemberRepository members;
    @MockitoBean
    BoardService boardService;
    @MockitoBean
    CommentService commentService;

    @BeforeEach
    void setUp() {
        given(sessions.getMemberId("s1")).willReturn("me@test.com");
        given(sessions.extendIfRemembered("s1")).willReturn(null); // Mockito 기본값은 Duration.ZERO
        given(members.findByMemberId("me@test.com")).willReturn(new Member("me@test.com", "pw", "나", null, Role.MEMBER));
        given(boardService.findBoardResponseDtoByBoardId(1L)).willReturn(
                new BoardResponseDto(1L, "제목", "내용", 1L, 0L, LocalDateTime.now(), null, 1L, "me@test.com", "나"));
    }

    @Test
    void 세션이_살아_있으면_회원_API가_열리고_내_글로_보인다() throws Exception {
        mockMvc.perform(get("/api/v1/members/me").cookie(SESSION)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/boards/1").cookie(SESSION)).andExpect(jsonPath("$.data.mine").value(true));
        mockMvc.perform(get("/api/v1/auth/me").cookie(SESSION)).andExpect(jsonPath("$.data.role").value("MEMBER"));
    }

    @Test
    void 세션이_없으면_회원_API는_401이고_공개_API는_열린다() throws Exception {
        mockMvc.perform(get("/api/v1/members/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/boards/1")).andExpect(status().isOk()).andExpect(jsonPath("$.data.mine").value(false));
        mockMvc.perform(get("/api/v1/auth/me")).andExpect(jsonPath("$.data.role").value("GUEST"));
    }

    @Test
    void Redis가_멈추면_공개_API는_열리고_나머지는_로그아웃이_아니라_503이다() throws Exception {
        given(sessions.getMemberId("s1")).willThrow(new RedisConnectionFailureException("연결 실패"));

        mockMvc.perform(get("/api/v1/boards/1").cookie(SESSION)).andExpect(status().isOk()).andExpect(jsonPath("$.data.mine").value(false));
        mockMvc.perform(get("/api/v1/members/me").cookie(SESSION)).andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/api/v1/auth/me").cookie(SESSION)).andExpect(status().isServiceUnavailable());
        // 세션 쿠키가 없는 사람은 Redis를 보지 않으므로 그대로 비로그인이다
        mockMvc.perform(get("/api/v1/auth/me")).andExpect(jsonPath("$.data.role").value("GUEST"));
    }

    @Test
    void 관리자_삭제는_관리자만_할_수_있다() throws Exception {
        given(sessions.getMemberId("admin")).willReturn("admin@test.com");
        given(sessions.extendIfRemembered("admin")).willReturn(null);
        given(members.findByMemberId("admin@test.com")).willReturn(new Member("admin@test.com", "pw", "운영", null, Role.ADMIN));
        Cookie admin = new Cookie("SESSION_ID", "admin");

        mockMvc.perform(delete("/api/v1/admin/boards/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/admin/boards/1").cookie(SESSION)).andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/admin/comments/2").cookie(SESSION)).andExpect(status().isForbidden());
        verify(boardService, never()).deleteBoardByAdmin(1L);
        verify(commentService, never()).deleteCommentByAdmin(2L);

        mockMvc.perform(delete("/api/v1/admin/boards/1").cookie(admin)).andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/admin/comments/2").cookie(admin)).andExpect(status().isOk());
        verify(boardService).deleteBoardByAdmin(1L);
        verify(commentService).deleteCommentByAdmin(2L);
    }

    @Test
    void 공개_응답에도_로그인_쿠키가_실릴_수_있어_캐시를_막는다() throws Exception {
        given(sessions.extendIfRemembered("s1")).willReturn(Duration.ofDays(14));

        mockMvc.perform(get("/api/v1/boards/1").cookie(SESSION))
                .andExpect(cookie().value("SESSION_ID", "s1"))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }
}
