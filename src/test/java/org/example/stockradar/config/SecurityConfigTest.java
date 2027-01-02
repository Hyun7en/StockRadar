package org.example.stockradar.config;

import jakarta.servlet.http.Cookie;
import org.example.stockradar.feature.admin.controller.AdminTodoController;
import org.example.stockradar.feature.auth.accesslog.AdminAccessLog;
import org.example.stockradar.feature.auth.accesslog.AdminAccessLogRepository;
import org.example.stockradar.feature.auth.controller.AuthApiController;
import org.example.stockradar.feature.auth.controller.MemberApiController;
import org.example.stockradar.feature.auth.controller.WithdrawalIdentityController;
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
import org.example.stockradar.feature.auth.service.WithdrawalIdentityService;
import org.example.stockradar.feature.board.controller.BoardAdminController;
import org.example.stockradar.feature.board.controller.BoardApiController;
import org.example.stockradar.feature.board.controller.BoardImageController;
import org.example.stockradar.feature.board.controller.CommentController;
import org.example.stockradar.feature.board.controller.MyPostController;
import org.example.stockradar.feature.board.controller.ReportAdminController;
import org.example.stockradar.feature.board.controller.ReportController;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.dto.CommentEditRequestDto;
import org.example.stockradar.feature.board.dto.ReportRequestDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.ReportReason;
import org.example.stockradar.feature.board.entity.ReportResult;
import org.example.stockradar.feature.board.entity.ReportTarget;
import org.example.stockradar.feature.board.image.BoardImageService;
import org.example.stockradar.feature.board.service.BoardAdminService;
import org.example.stockradar.feature.board.service.BoardLikeService;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.feature.board.service.CommentService;
import org.example.stockradar.feature.board.service.ReportService;
import org.example.stockradar.feature.inquiry.controller.CustomerInquiryProcessingController;
import org.example.stockradar.feature.inquiry.controller.MyInquiryController;
import org.example.stockradar.feature.inquiry.dto.MyInquiryEditDto;
import org.example.stockradar.feature.inquiry.service.CustomerInquiryProcessingService;
import org.example.stockradar.feature.inquiry.service.CustomerInquiryService;
import org.example.stockradar.feature.news.controller.NewsAdminController;
import org.example.stockradar.feature.news.controller.NewsController;
import org.example.stockradar.feature.news.dto.NewsRequestDto;
import org.example.stockradar.feature.news.entity.NewsCategory;
import org.example.stockradar.feature.news.service.NewsService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 세션 쿠키가 실제 보안 필터를 지나 어떻게 처리되는지 확인한다 (ADR 0019) */
@WebMvcTest(controllers = {AuthApiController.class, MemberApiController.class, WithdrawalIdentityController.class, BoardApiController.class, BoardImageController.class, CommentController.class, BoardAdminController.class, MyPostController.class, ReportController.class, ReportAdminController.class, NewsController.class, NewsAdminController.class, CustomerInquiryProcessingController.class, MyInquiryController.class, AdminTodoController.class}, properties = {
        // 소셜 로그인 설정 검증만 통과시키는 값 (실제 로그인은 하지 않는다)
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
        WithdrawalIdentityService.class,
})
class SecurityConfigTest {

    private static final Cookie SESSION = new Cookie("SESSION_ID", "s1");

    @Autowired
    MockMvc mockMvc;
    @Autowired
    AuthService authService;
    @Autowired
    WithdrawalIdentityService identityService;
    @MockitoBean
    LoginSessionService sessions;
    @MockitoBean
    MemberRepository members;
    @MockitoBean
    AdminAccessLogRepository accessLogs;
    @MockitoBean
    BoardService boardService;
    @MockitoBean
    BoardAdminService boardAdminService;
    @MockitoBean
    BoardLikeService boardLikeService;
    @MockitoBean
    BoardImageService imageService;
    @MockitoBean
    CommentService commentService;
    @MockitoBean
    ReportService reportService;
    @MockitoBean
    NewsService newsService;
    @MockitoBean
    CustomerInquiryProcessingService inquiryService;
    @MockitoBean
    CustomerInquiryService myInquiryService;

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
    void 모든_기기에서_로그아웃은_로그인한_본인의_세션만_끊고_쿠키를_지운다() throws Exception {
        // 공개인 /api/v1/auth/** 아래에 있지만 로그인이 필요하다 (#363)
        mockMvc.perform(post("/api/v1/auth/logout-all")).andExpect(status().isUnauthorized());
        verifyNoInteractions(authService);

        mockMvc.perform(post("/api/v1/auth/logout-all?memberId=other@test.com").cookie(SESSION))
                .andExpect(status().isOk())
                .andExpect(cookie().maxAge("SESSION_ID", 0));
        verify(authService).logoutAll("me@test.com");
        verifyNoMoreInteractions(authService);
    }

    @Test
    void 탈퇴_본인_확인은_로그인한_본인만_시작하고_확인한다() throws Exception {
        String code = "{\"code\":\"123456\"}";
        mockMvc.perform(post("/api/v1/members/me/withdrawal/code")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/members/me/withdrawal/code/verify").contentType(MediaType.APPLICATION_JSON).content(code)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/members/me/withdrawal/social/google")).andExpect(status().isUnauthorized());
        verifyNoInteractions(identityService);

        given(identityService.startSocial("me@test.com", "google")).willReturn("t-1");
        mockMvc.perform(post("/api/v1/members/me/withdrawal/code").cookie(SESSION)).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/members/me/withdrawal/code/verify").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(code)).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/members/me/withdrawal/social/google").cookie(SESSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authorizationUrl").value("/oauth2/authorization/google?for=withdraw"))
                .andExpect(cookie().value("OAUTH_WITHDRAW", "t-1"))
                .andExpect(cookie().httpOnly("OAUTH_WITHDRAW", true));
        verify(identityService).sendCode("me@test.com");
        verify(identityService).confirmCode("me@test.com", "123456");
    }

    @Test
    void 세션을_확인하지_못하면_모든_기기에서_로그아웃도_503이다() throws Exception {
        given(sessions.getMemberId("s1")).willThrow(new RedisConnectionFailureException("연결 실패"));

        mockMvc.perform(post("/api/v1/auth/logout-all").cookie(SESSION)).andExpect(status().isServiceUnavailable());
        verifyNoInteractions(authService);
    }

    @Test
    void 내가_쓴_글과_댓글은_로그인한_본인_것만_찾고_비로그인은_401이다() throws Exception {
        given(boardService.findMyBoards(any(), any())).willReturn(Page.empty());
        given(commentService.findMyComments(any(), any())).willReturn(Page.empty());

        // 주소에 다른 회원을 적어도 세션의 회원으로만 찾는다
        mockMvc.perform(get("/api/v1/members/me/boards?memberId=other@test.com&page=2").cookie(SESSION)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/members/me/comments?memberId=other@test.com&page=-1").cookie(SESSION)).andExpect(status().isOk());
        verify(boardService).findMyBoards("me@test.com", PageRequest.of(2, 10));
        verify(commentService).findMyComments("me@test.com", PageRequest.of(0, 10));

        mockMvc.perform(get("/api/v1/members/me/boards")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/members/me/comments")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/members/me/interests")).andExpect(status().isUnauthorized());
    }

    @Test
    void 내_문의는_세션의_회원으로만_찾고_비로그인은_401이다() throws Exception {
        given(myInquiryService.getMyInquiries(any(), any(), any())).willReturn(Page.empty());
        String edit = "{\"title\":\"제목\",\"content\":\"내용\"}";
        String url = "/api/v1/members/me/inquiries";

        for (RequestBuilder request : List.of(get(url), get(url + "/summary"), post(url + "/7/read"), delete(url + "/7"),
                put(url + "/7").contentType(MediaType.APPLICATION_JSON).content(edit))) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(myInquiryService);

        mockMvc.perform(get(url + "?memberId=other@test.com&category=2&page=-1").cookie(SESSION)).andExpect(status().isOk());
        mockMvc.perform(get(url + "/summary").cookie(SESSION)).andExpect(status().isOk());
        mockMvc.perform(post(url + "/7/read").cookie(SESSION)).andExpect(status().isOk());
        mockMvc.perform(put(url + "/7").contentType(MediaType.APPLICATION_JSON).content(edit).cookie(SESSION)).andExpect(status().isOk());
        mockMvc.perform(put(url + "/7").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\" \",\"content\":\"내용\"}").cookie(SESSION))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete(url + "/7").cookie(SESSION)).andExpect(status().isOk());
        verify(myInquiryService).getMyInquiries("me@test.com", 2, PageRequest.of(0, 10));
        verify(myInquiryService).getMySummary("me@test.com");
        verify(myInquiryService).readAnswer(7L, "me@test.com");
        verify(myInquiryService).editInquiry(7L, new MyInquiryEditDto("제목", "내용"), "me@test.com");
        verify(myInquiryService).cancelInquiry(7L, "me@test.com");
    }

    private static final String GUEST_POST = "{\"boardTitle\":\"제목\",\"category\":\"FREE\",\"content\":\"내용\",\"guestNickname\":\"손님\",\"guestPassword\":\"1234\"}";
    private static final String GUEST_COMMENT = "{\"content\":\"댓글\",\"guestNickname\":\"손님\",\"guestPassword\":\"1234\"}";
    private static final String PASSWORD = "{\"password\":\"1234\"}";

    @Test
    void 로그인하지_않아도_닉네임과_비밀번호로_글과_댓글을_쓴다() throws Exception {
        given(boardService.saveGuestBoard(any(), any())).willReturn(Board.builder().boardId(9L).build());
        given(commentService.insertGuestComment(any(), any(), any())).willReturn(9L);

        mockMvc.perform(post("/api/v1/boards").contentType(MediaType.APPLICATION_JSON).content(GUEST_POST)).andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/boards/1/comments").contentType(MediaType.APPLICATION_JSON).content(GUEST_COMMENT))
                .andExpect(status().isCreated());
    }

    @Test
    void 세션을_확인하지_못하면_글과_댓글을_쓰고_고치고_지우는_요청은_503이다() throws Exception {
        // 로그인한 회원을 비회원으로 다루거나 "로그인하세요"(401)로 보내지 않는다 (ADR 0019, #215)
        given(sessions.getMemberId("s1")).willThrow(new RedisConnectionFailureException("연결 실패"));

        mockMvc.perform(post("/api/v1/boards").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(GUEST_POST))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(put("/api/v1/boards/1").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(GUEST_POST))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(delete("/api/v1/boards/1").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(PASSWORD))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(post("/api/v1/boards/1/comments").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(GUEST_COMMENT))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(put("/api/v1/comments/2").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(GUEST_COMMENT))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(delete("/api/v1/comments/2").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(PASSWORD))
                .andExpect(status().isServiceUnavailable());
        for (String path : new String[]{"/api/v1/boards/1/password-check", "/api/v1/comments/2/password-check"}) {
            mockMvc.perform(post(path).cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(PASSWORD))
                    .andExpect(status().isServiceUnavailable());
        }
        verifyNoInteractions(boardService, commentService);
    }

    @Test
    void 댓글_고치기는_로그인하지_않아도_부르고_로그인했으면_누구인지_넘긴다() throws Exception {
        String edit = "{\"content\":\"고침\",\"guestPassword\":\"1234\"}";
        mockMvc.perform(put("/api/v1/comments/2").contentType(MediaType.APPLICATION_JSON).content(edit))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("1234"))));
        verify(commentService).editComment(2L, new CommentEditRequestDto("고침", "1234", null), null);

        mockMvc.perform(put("/api/v1/comments/2").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"고침\"}"))
                .andExpect(status().isOk());
        verify(commentService).editComment(2L, new CommentEditRequestDto("고침", null, null), "me@test.com");

        for (String content : new String[]{"  ", "가".repeat(226)}) {
            mockMvc.perform(put("/api/v1/comments/3").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"" + content + "\"}"))
                    .andExpect(status().isBadRequest());
        }
        verify(commentService, never()).editComment(eq(3L), any(), any());
        assertThat(new CommentEditRequestDto("고침", "1234", "my-pw1").toString()).doesNotContain("1234", "my-pw1"); // 로그에 남지 않게
    }

    @Test
    void 비밀번호_확인은_로그인하지_않아도_부르고_주소로는_부를_수_없다() throws Exception {
        given(boardService.checkPassword(1L, "1234", null)).willReturn(true);
        given(commentService.checkPassword(2L, "1234", null)).willReturn(true);

        mockMvc.perform(post("/api/v1/boards/1/password-check").contentType(MediaType.APPLICATION_JSON).content(PASSWORD)).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/comments/2/password-check").contentType(MediaType.APPLICATION_JSON).content(PASSWORD)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/boards/1/password-check?password=1234")).andExpect(status().isUnauthorized());
    }

    @Test
    void 추천은_회원만_하고_인기글은_누구나_본다() throws Exception {
        mockMvc.perform(put("/api/v1/boards/1/like")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/boards/1/like")).andExpect(status().isUnauthorized());
        verifyNoInteractions(boardService, boardLikeService);

        mockMvc.perform(get("/api/v1/boards/popular")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/boards/models")).andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/boards/1/like").cookie(SESSION)).andExpect(status().isOk());
        verify(boardLikeService).like(1L, "me@test.com");
        mockMvc.perform(delete("/api/v1/boards/1/like").cookie(SESSION)).andExpect(status().isOk());
        verify(boardLikeService).unlike(1L, "me@test.com");
    }

    @Test
    void 작성_IP는_관리자만_본다() throws Exception {
        given(sessions.getMemberId("admin")).willReturn("admin@test.com");
        given(sessions.extendIfRemembered("admin")).willReturn(null);
        given(members.findByMemberId("admin@test.com")).willReturn(new Member("admin@test.com", "pw", "운영", null, Role.ADMIN));
        given(boardAdminService.findGuestIp(1L)).willReturn("1.2.3.4");
        given(commentService.findGuestIp(2L)).willReturn("5.6.7.8");
        Cookie admin = new Cookie("SESSION_ID", "admin");

        mockMvc.perform(get("/api/v1/admin/boards/1/ip")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/boards/1/ip").cookie(SESSION)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/comments/2/ip").cookie(SESSION)).andExpect(status().isForbidden());
        verifyNoInteractions(commentService);

        mockMvc.perform(get("/api/v1/admin/boards/1/ip").cookie(admin)).andExpect(jsonPath("$.data.ip").value("1.2.3.4"));
        mockMvc.perform(get("/api/v1/admin/comments/2/ip").cookie(admin)).andExpect(jsonPath("$.data.ip").value("5.6.7.8"));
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
        verify(boardAdminService, never()).deleteBoardByAdmin(1L);
        verify(commentService, never()).deleteCommentByAdmin(2L);

        mockMvc.perform(delete("/api/v1/admin/boards/1").cookie(admin)).andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/admin/comments/2").cookie(admin)).andExpect(status().isOk());
        verify(boardAdminService).deleteBoardByAdmin(1L);
        verify(commentService).deleteCommentByAdmin(2L);
    }

    @Test
    void 신고_목록은_관리자만_본다() throws Exception {
        given(sessions.getMemberId("admin")).willReturn("admin@test.com");
        given(sessions.extendIfRemembered("admin")).willReturn(null);
        given(members.findByMemberId("admin@test.com")).willReturn(new Member("admin@test.com", "pw", "운영", null, Role.ADMIN));
        given(reportService.findHandledReports(PageRequest.of(0, 10))).willReturn(Page.empty(PageRequest.of(0, 10)));

        for (String path : List.of("/api/v1/admin/reports", "/api/v1/admin/reports/done")) {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
            mockMvc.perform(get(path).cookie(SESSION)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(reportService);

        mockMvc.perform(get("/api/v1/admin/reports/done?page=-1").cookie(new Cookie("SESSION_ID", "admin")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void 처리할_문의와_신고의_수는_관리자만_본다() throws Exception {
        given(sessions.getMemberId("admin")).willReturn("admin@test.com");
        given(sessions.extendIfRemembered("admin")).willReturn(null);
        given(members.findByMemberId("admin@test.com")).willReturn(new Member("admin@test.com", "pw", "운영", null, Role.ADMIN));
        given(inquiryService.countWaiting()).willReturn(2L);
        given(reportService.countOpenTargets()).willReturn(3L);

        mockMvc.perform(get("/api/v1/admin/todo")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/todo").cookie(SESSION)).andExpect(status().isForbidden());
        verifyNoInteractions(inquiryService, reportService);

        mockMvc.perform(get("/api/v1/admin/todo").cookie(new Cookie("SESSION_ID", "admin"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inquiries").value(2)).andExpect(jsonPath("$.data.reports").value(3));
    }

    @Test
    void 지운_글과_댓글은_관리자만_되살린다() throws Exception {
        given(sessions.getMemberId("admin")).willReturn("admin@test.com");
        given(sessions.extendIfRemembered("admin")).willReturn(null);
        given(members.findByMemberId("admin@test.com")).willReturn(new Member("admin@test.com", "pw", "운영", null, Role.ADMIN));

        for (String path : List.of("/api/v1/admin/boards/1/restore", "/api/v1/admin/comments/2/restore")) {
            mockMvc.perform(post(path)).andExpect(status().isUnauthorized());
            mockMvc.perform(post(path).cookie(SESSION)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(boardService, boardAdminService, commentService);

        mockMvc.perform(post("/api/v1/admin/boards/1/restore").cookie(new Cookie("SESSION_ID", "admin"))).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/comments/2/restore").cookie(new Cookie("SESSION_ID", "admin"))).andExpect(status().isOk());
        verify(boardAdminService).restoreBoardByAdmin(1L);
        verify(commentService).restoreCommentByAdmin(2L);
    }

    @Test
    void 신고는_누구나_하고_세션을_확인하지_못하면_503이다() throws Exception {
        String report = "{\"reason\":\"SPAM\"}";
        ReportRequestDto spam = new ReportRequestDto(ReportReason.SPAM, null, null);

        mockMvc.perform(post("/api/v1/boards/1/reports").contentType(MediaType.APPLICATION_JSON).content(report)).andExpect(status().isCreated());
        verify(reportService).reportAsGuest(ReportTarget.board(1L), spam, "127.0.0.1");
        mockMvc.perform(post("/api/v1/comments/2/reports").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(report)).andExpect(status().isCreated());
        verify(reportService).reportAsMember(ReportTarget.comment(2L), spam, "me@test.com");
        mockMvc.perform(get("/api/v1/boards/1/reports").cookie(SESSION)).andExpect(status().isMethodNotAllowed());

        given(sessions.getMemberId("s1")).willThrow(new RedisConnectionFailureException("연결 실패"));
        for (String path : new String[]{"/api/v1/boards/1/reports", "/api/v1/comments/2/reports"}) {
            mockMvc.perform(post(path).cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(report)).andExpect(status().isServiceUnavailable());
        }
        verifyNoMoreInteractions(reportService);
    }

    @Test
    void 신고의_입력이_틀리면_400이고_오류에_이메일이_없다() throws Exception {
        for (String body : new String[]{"{}", "{\"reason\":\"없는 이유\"}", "{\"reason\":\"SPAM\",\"email\":\"not-an-email\"}",
                "{\"reason\":\"SPAM\",\"email\":\"가@test.com\"}", "{\"reason\":\"SPAM\",\"detail\":\"" + "가".repeat(501) + "\"}"}) {
            mockMvc.perform(post("/api/v1/boards/1/reports").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().string(not(containsString("not-an-email"))));
        }
        verifyNoInteractions(reportService);

        mockMvc.perform(post("/api/v1/boards/1/reports").contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"OTHER\",\"detail\":\"" + "가".repeat(500) + "\",\"email\":\"\"}")).andExpect(status().isCreated());
    }

    @Test
    void 신고_목록과_처리는_관리자만_한다() throws Exception {
        given(sessions.getMemberId("admin")).willReturn("admin@test.com");
        given(sessions.extendIfRemembered("admin")).willReturn(null);
        given(members.findByMemberId("admin@test.com")).willReturn(new Member("admin@test.com", "pw", "운영", null, Role.ADMIN));
        given(reportService.findOpenReports(any())).willReturn(Page.empty());
        Cookie admin = new Cookie("SESSION_ID", "admin");
        String delete = "{\"result\":\"DELETED\"}";

        mockMvc.perform(get("/api/v1/admin/reports")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/reports").cookie(SESSION)).andExpect(status().isForbidden());
        for (String path : new String[]{"/api/v1/admin/boards/1/reports/resolve", "/api/v1/admin/comments/2/reports/resolve"}) {
            mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(delete)).andExpect(status().isUnauthorized());
            mockMvc.perform(post(path).cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(delete)).andExpect(status().isForbidden());
            mockMvc.perform(post(path).cookie(admin).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(reportService);

        mockMvc.perform(get("/api/v1/admin/reports?page=-1").cookie(admin)).andExpect(status().isOk());
        verify(reportService).findOpenReports(PageRequest.of(0, 10));
        mockMvc.perform(post("/api/v1/admin/boards/1/reports/resolve").cookie(admin).contentType(MediaType.APPLICATION_JSON).content(delete)).andExpect(status().isOk());
        verify(reportService).resolve(ReportTarget.board(1L), ReportResult.DELETED);
        mockMvc.perform(post("/api/v1/admin/comments/2/reports/resolve").cookie(admin).contentType(MediaType.APPLICATION_JSON).content("{\"result\":\"KEPT\"}")).andExpect(status().isOk());
        verify(reportService).resolve(ReportTarget.comment(2L), ReportResult.KEPT);
    }

    @Test
    void 뉴스는_누구나_보고_올리기와_고치기와_지우기는_관리자만_한다() throws Exception {
        Cookie admin = loginAsAdmin();
        String news = news("https://example.com/a");

        mockMvc.perform(get("/api/v1/news?category=AI&page=2")).andExpect(status().isOk());
        verify(newsService).findNews(NewsCategory.AI, null, PageRequest.of(2, 9));
        mockMvc.perform(get("/api/v1/news?model=rtx5070")).andExpect(status().isOk());
        verify(newsService).findNews(null, "rtx5070", PageRequest.of(0, 9));
        mockMvc.perform(get("/api/v1/news?category=없는분류")).andExpect(status().isBadRequest());
        verifyNoMoreInteractions(newsService);

        mockMvc.perform(get("/api/v1/admin/news")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/news").cookie(SESSION)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/admin/news").contentType(MediaType.APPLICATION_JSON).content(news)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/admin/news").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(news)).andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/admin/news/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/admin/news/1").cookie(SESSION)).andExpect(status().isForbidden());
        String on = "{\"featured\":true}";
        mockMvc.perform(put("/api/v1/admin/news/1").contentType(MediaType.APPLICATION_JSON).content(news)).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/admin/news/1").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(news)).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/admin/news/1/featured").contentType(MediaType.APPLICATION_JSON).content(on)).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/admin/news/1/featured").cookie(SESSION).contentType(MediaType.APPLICATION_JSON).content(on)).andExpect(status().isForbidden());
        verifyNoMoreInteractions(newsService);

        given(newsService.findAll(any())).willReturn(Page.empty());
        mockMvc.perform(get("/api/v1/admin/news?page=-1").cookie(admin)).andExpect(status().isOk());
        verify(newsService).findAll(PageRequest.of(0, 10));
        mockMvc.perform(post("/api/v1/admin/news").cookie(admin).contentType(MediaType.APPLICATION_JSON).content(news)).andExpect(status().isCreated());
        NewsRequestDto written = new NewsRequestDto("https://example.com/a", "제목", "예시 매체 A", NewsCategory.GUIDE, "소개", "rtx5070",
                LocalDate.of(2026, 12, 30), List.of("볼 것 하나"), false);
        verify(newsService).add(written);
        mockMvc.perform(put("/api/v1/admin/news/1").cookie(admin).contentType(MediaType.APPLICATION_JSON).content(news)).andExpect(status().isOk());
        verify(newsService).edit(1L, written);
        mockMvc.perform(put("/api/v1/admin/news/1/featured").cookie(admin).contentType(MediaType.APPLICATION_JSON).content(on)).andExpect(status().isOk());
        verify(newsService).setFeatured(1L, true);
        mockMvc.perform(put("/api/v1/admin/news/1/featured").cookie(admin).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/v1/admin/news/1").cookie(admin)).andExpect(status().isOk());
        verify(newsService).delete(1L);
    }

    @Test
    void 뉴스_주소는_http와_https만_받고_빈_값과_너무_긴_값은_400이다() throws Exception {
        Cookie admin = loginAsAdmin();
        String url = "https://example.com/a";
        for (String body : new String[]{
                news(""), news("   "), news("javascript:alert(1)"), news(" javascript:alert('https://example.com')"), news("data:text/html,x"),
                news("//example.com/a"), news("example.com/a"), news("https://"), news("https:///a"), news("https://example.com/a b"),
                news("https://example.com/\\njavascript:alert(1)"), news("https://example.com/" + "a".repeat(481)),
                news(url).replace("\"제목\"", "\"  \""), news(url).replace("제목", "가".repeat(101)),
                news(url).replace("예시 매체 A", " "), news(url).replace("예시 매체 A", "가".repeat(51)),
                news(url).replace("소개", ""), news(url).replace("소개", "가".repeat(201)),
                news(url).replace("GUIDE", "없는분류"), news(url).replace("\"GUIDE\"", "null"),
                news(url).replace("\"2026-12-30\"", "null"), news(url).replace("2026-12-30", LocalDate.now().plusDays(1).toString()), news(url).replace("2026-12-30", "어제"),
                news(url).replace("\"볼 것 하나\"", "\"1\",\"2\",\"3\",\"4\""), news(url).replace("볼 것 하나", "1\\n2\\n3\\n4"), news(url).replace("볼 것 하나", "가".repeat(61)), "{}"}) {
            mockMvc.perform(post("/api/v1/admin/news").cookie(admin).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(put("/api/v1/admin/news/1").cookie(admin).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(newsService);

        // 앞뒤 공백은 지우고 길이를 센다. 오늘 나온 기사까지, 빈 줄을 뺀 세 줄까지 받는다
        String longest = "HTTP://example.com/" + "a".repeat(481);
        mockMvc.perform(post("/api/v1/admin/news").cookie(admin).contentType(MediaType.APPLICATION_JSON)
                .content(news("  " + longest + " ").replace("제목", " " + "가".repeat(100) + " ")
                        .replace("2026-12-30", LocalDate.now().toString()).replace("\"볼 것 하나\"", "\"1\",\" \",\"2\",\"" + "가".repeat(60) + "\""))).andExpect(status().isCreated());
        verify(newsService).add(new NewsRequestDto(longest, "가".repeat(100), "예시 매체 A", NewsCategory.GUIDE, "소개", "rtx5070",
                LocalDate.now(), List.of("1", "2", "가".repeat(60)), false));
    }

    private static String news(String url) {
        return "{\"url\":\"" + url + "\",\"title\":\"제목\",\"source\":\"예시 매체 A\",\"category\":\"GUIDE\",\"summary\":\"소개\","
                + "\"model\":\"rtx5070\",\"publishedOn\":\"2026-12-30\",\"points\":[\"볼 것 하나\"],\"featured\":false}";
    }

    private Cookie loginAsAdmin() {
        given(sessions.getMemberId("admin")).willReturn("admin@test.com");
        given(sessions.extendIfRemembered("admin")).willReturn(null);
        given(members.findByMemberId("admin@test.com")).willReturn(new Member("admin@test.com", "pw", "운영", null, Role.ADMIN));
        return new Cookie("SESSION_ID", "admin");
    }

    @Test
    void 관리자_API를_부르면_처리하기_전에_접속기록을_한_줄_남긴다() throws Exception {
        Cookie admin = loginAsAdmin();
        ReflectionTestUtils.setField(members.findByMemberId("admin@test.com"), "memberCode", 7L); // DB가 매기는 번호
        given(newsService.findAll(any())).willReturn(Page.empty());

        mockMvc.perform(get("/api/v1/admin/boards/1/ip").cookie(admin).with(request -> {
            request.setRemoteAddr("1.2.3.4");
            return request;
        })).andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/admin/comments/2").cookie(admin)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/admin/news?page=3").cookie(admin)).andExpect(status().isOk());
        // 긴 주소는 잘라서 남기고 요청은 그대로 처리한다
        mockMvc.perform(get("/api/v1/admin/news?page=3&q=" + "a".repeat(600)).cookie(admin)).andExpect(status().isOk());

        ArgumentCaptor<AdminAccessLog> saved = ArgumentCaptor.forClass(AdminAccessLog.class);
        verify(accessLogs, times(4)).save(saved.capture());
        AdminAccessLog first = saved.getAllValues().get(0);
        assertThat(first.getMemberCode()).isEqualTo(7L);
        assertThat(first.getIp()).isEqualTo("1.2.3.4");
        assertThat(first.getAccessedAt()).isCloseTo(LocalDateTime.now(), within(1, ChronoUnit.MINUTES));
        assertThat(saved.getAllValues()).extracting(log -> log.getMethod() + " " + log.getPath()).startsWith(
                "GET /api/v1/admin/boards/1/ip", "DELETE /api/v1/admin/comments/2", "GET /api/v1/admin/news?page=3");
        assertThat(saved.getAllValues().get(3).getPath()).hasSize(500).startsWith("/api/v1/admin/news?page=3&q=aaa");
    }

    @Test
    void 처리한_문의를_보거나_답변_메일을_다시_보낼_때도_관리자만_되고_접속기록이_남는다() throws Exception {
        String base = "/api/v1/admin/inquiries";
        for (var request : List.of(get(base + "/answered"), get(base + "/counts"), post(base + "/3/answer/mail"))) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
        for (var request : List.of(get(base + "/answered"), get(base + "/counts"), post(base + "/3/answer/mail"))) {
            mockMvc.perform(request.cookie(SESSION)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(accessLogs, inquiryService);

        Cookie admin = loginAsAdmin();
        given(inquiryService.getAnsweredInquiries(any())).willReturn(Page.empty());
        mockMvc.perform(get(base + "/answered?page=1").cookie(admin)).andExpect(status().isOk());
        mockMvc.perform(get(base + "/counts").cookie(admin)).andExpect(status().isOk());
        mockMvc.perform(post(base + "/3/answer/mail").cookie(admin)).andExpect(status().isOk());

        ArgumentCaptor<AdminAccessLog> saved = ArgumentCaptor.forClass(AdminAccessLog.class);
        verify(accessLogs, times(3)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(log -> log.getMethod() + " " + log.getPath())
                .containsExactly("GET " + base + "/answered?page=1", "GET " + base + "/counts", "POST " + base + "/3/answer/mail");
    }

    @Test
    void 관리자가_아니거나_관리자_API가_아니면_접속기록을_남기지_않는다() throws Exception {
        mockMvc.perform(get("/api/v1/admin/boards/1/ip")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/boards/1/ip").cookie(SESSION)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/boards/1").cookie(loginAsAdmin())).andExpect(status().isOk());

        verifyNoInteractions(accessLogs);
    }

    @Test
    void 접속기록을_남기지_못하면_관리자_요청을_처리하지_않는다() throws Exception {
        Cookie admin = loginAsAdmin();
        given(accessLogs.save(any())).willThrow(new DataAccessResourceFailureException("저장 실패"));

        mockMvc.perform(get("/api/v1/admin/boards/1/ip").cookie(admin)).andExpect(status().isInternalServerError());
        mockMvc.perform(delete("/api/v1/admin/boards/1").cookie(admin)).andExpect(status().isInternalServerError());

        verifyNoInteractions(boardService, boardAdminService);
    }

    @Test
    void 공개_응답에도_로그인_쿠키가_실릴_수_있어_캐시를_막는다() throws Exception {
        given(sessions.extendIfRemembered("s1")).willReturn(Duration.ofDays(14));

        mockMvc.perform(get("/api/v1/boards/1").cookie(SESSION))
                .andExpect(cookie().value("SESSION_ID", "s1"))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void 사진_올리기는_회원만이고_비로그인은_횟수도_세지_않고_401이다() throws Exception {
        mockMvc.perform(multipart("/api/v1/images").file("file", new byte[]{1})).andExpect(status().isUnauthorized());
        verifyNoInteractions(imageService);

        mockMvc.perform(multipart("/api/v1/images").file("file", new byte[]{1}).cookie(SESSION)).andExpect(status().isCreated());
        verify(imageService).countUpload("me@test.com");
    }

    @Test
    void 사진_보기는_공개이고_형식을_고정하고_저장하지_못하게_한다(@TempDir Path directory) throws Exception {
        UUID imageId = UUID.randomUUID();
        // 파일 내용이 HTML이어도 image/jpeg로만 나간다
        Path html = Files.writeString(directory.resolve("a.html"), "<script>1</script>");
        given(imageService.findFile(imageId)).willReturn(html);
        given(imageService.findSmallFile(imageId)).willReturn(html);

        for (String path : List.of("/api/v1/images/" + imageId, "/api/v1/images/" + imageId + "/small")) {
            mockMvc.perform(get(path).accept(MediaType.TEXT_HTML, MediaType.ALL))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("Cache-Control", containsString("no-store")));
        }

        mockMvc.perform(get("/api/v1/images/..%2Fa")).andExpect(status().is4xxClientError());
        mockMvc.perform(get("/api/v1/images/a.html")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/images/a.html/small")).andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/v1/images/" + imageId)).andExpect(status().isUnauthorized());
    }

    @Test
    void 이미지만_받겠다는_요청에도_없는_사진은_500이_아니라_404로_답한다() throws Exception {
        UUID imageId = UUID.randomUUID();
        given(imageService.findFile(imageId)).willThrow(new BusinessException(ErrorCode.IMAGE_NOT_FOUND));

        mockMvc.perform(get("/api/v1/images/" + imageId).accept("image/*"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.IMAGE_NOT_FOUND.getErrorCode()));
        mockMvc.perform(get("/api/v1/images/a").accept("image/*")).andExpect(status().isBadRequest());
    }
}
