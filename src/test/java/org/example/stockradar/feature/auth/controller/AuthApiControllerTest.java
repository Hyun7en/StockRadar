package org.example.stockradar.feature.auth.controller;

import org.example.stockradar.feature.auth.jwt.AuthCookieManager;
import org.example.stockradar.feature.auth.jwt.JwtTokenProvider;
import org.example.stockradar.feature.auth.jwt.RefreshTokenRedisService;
import org.example.stockradar.feature.auth.service.AuthService;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.auth.service.EmailVerificationService;
import org.example.stockradar.feature.auth.service.PhoneVerificationService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthApiControllerTest {

    private final CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
    private final AuthCookieManager cookieManager = spy(new AuthCookieManager(false));
    private final AuthService authService = mock(AuthService.class);
    private final PhoneVerificationService phoneVerificationService = mock(PhoneVerificationService.class);
    private final EmailVerificationService emailVerificationService = mock(EmailVerificationService.class);
    private final RefreshTokenRedisService refreshTokenRedisService = mock(RefreshTokenRedisService.class);
    private final JwtTokenProvider jwtTokenProvider = mock(JwtTokenProvider.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthApiController(userDetailsService,
                        jwtTokenProvider, refreshTokenRedisService, cookieManager,
                        authService, phoneVerificationService, emailVerificationService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 비로그인이면_401이_아니라_GUEST() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("GUEST"))
                .andExpect(jsonPath("$.data.memberId").doesNotExist())
                .andExpect(jsonPath("$.data.refreshable").value(false));
    }

    @Test
    void 비로그인이어도_유효한_세션이_있으면_갱신_가능() throws Exception {
        given(refreshTokenRedisService.getMemberId("s1")).willReturn("me");

        mockMvc.perform(get("/api/v1/auth/me").cookie(new Cookie("SESSION_ID", "s1")))
                .andExpect(jsonPath("$.data.role").value("GUEST"))
                .andExpect(jsonPath("$.data.refreshable").value(true));
    }

    @Test
    void 세션_쿠키가_있어도_만료됐으면_갱신_불가() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me").cookie(new Cookie("SESSION_ID", "gone")))
                .andExpect(jsonPath("$.data.role").value("GUEST"))
                .andExpect(jsonPath("$.data.refreshable").value(false));
    }

    @Test
    void 로그인하면_아이디와_권한() throws Exception {
        given(userDetailsService.getMemberRole("me")).willReturn("ADMIN");

        mockMvc.perform(get("/api/v1/auth/me").principal(new UsernamePasswordAuthenticationToken("me", null, List.of())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberId").value("me"))
                .andExpect(jsonPath("$.data.role").value("ADMIN"));
    }

    @Test
    void 세션_쿠키가_없으면_토큰_갱신은_401() throws Exception {
        mockMvc.perform(post("/api/v1/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.UNAUTHORIZED.getErrorCode()));
    }

    @Test
    void 로그인_성공하면_쿠키_두_개를_붙이고_회원_요약을_준다() throws Exception {
        given(authService.login("me@test.com", "pw", false, "127.0.0.1")).willReturn(new AuthService.LoginResult("me@test.com", "MEMBER", "access", "session"));

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":\"me@test.com\",\"memberPw\":\"pw\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberId").value("me@test.com"))
                .andExpect(jsonPath("$.data.role").value("MEMBER"));
        // 유지를 고르지 않으면(안 보내도) 수명 없는 쿠키라 브라우저를 닫으면 지워진다 (#164)
        verify(cookieManager).addCookie(any(), eq(AuthCookieManager.ACCESS_TOKEN), eq("access"), eq(AuthCookieManager.UNTIL_BROWSER_CLOSES));
        verify(cookieManager).addCookie(any(), eq(AuthCookieManager.SESSION_ID), eq("session"), eq(AuthCookieManager.UNTIL_BROWSER_CLOSES));
    }

    @Test
    void 로그인_상태_유지를_고르면_세션_쿠키가_14일() throws Exception {
        given(authService.login("me@test.com", "pw", true, "127.0.0.1")).willReturn(new AuthService.LoginResult("me@test.com", "MEMBER", "access", "session"));

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":\"me@test.com\",\"memberPw\":\"pw\",\"rememberMe\":true}"))
                .andExpect(status().isOk())
                .andExpect(cookie().maxAge(AuthCookieManager.SESSION_ID, 14 * 24 * 60 * 60))
                .andExpect(cookie().maxAge(AuthCookieManager.ACCESS_TOKEN, -1));
    }

    @Test
    void 유지_중인_세션은_갱신할_때_쿠키_수명도_늘어난다() throws Exception {
        given(refreshTokenRedisService.getMemberId("s1")).willReturn("me");
        given(refreshTokenRedisService.extendIfRemembered("s1")).willReturn(Duration.ofDays(14));
        given(jwtTokenProvider.generateAccessToken("me")).willReturn("access");

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("SESSION_ID", "s1")))
                .andExpect(status().isOk())
                .andExpect(cookie().value(AuthCookieManager.ACCESS_TOKEN, "access"))
                .andExpect(cookie().value(AuthCookieManager.SESSION_ID, "s1"))
                .andExpect(cookie().maxAge(AuthCookieManager.SESSION_ID, 14 * 24 * 60 * 60));
    }

    @Test
    void 유지를_고르지_않은_세션은_갱신해도_세션_쿠키를_다시_주지_않는다() throws Exception {
        given(refreshTokenRedisService.getMemberId("s1")).willReturn("me");
        given(refreshTokenRedisService.extendIfRemembered("s1")).willReturn(null); // Mockito 기본값은 Duration.ZERO
        given(jwtTokenProvider.generateAccessToken("me")).willReturn("access");

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("SESSION_ID", "s1")))
                .andExpect(status().isOk())
                .andExpect(cookie().value(AuthCookieManager.ACCESS_TOKEN, "access"))
                .andExpect(cookie().doesNotExist(AuthCookieManager.SESSION_ID));
    }

    @Test
    void 로그인_실패는_401_LOGIN_FAILED이고_쿠키가_없다() throws Exception {
        given(authService.login("me@test.com", "bad", false, "127.0.0.1")).willThrow(new BusinessException(ErrorCode.LOGIN_FAILED));

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":\"me@test.com\",\"memberPw\":\"bad\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.LOGIN_FAILED.getErrorCode()));
        verify(cookieManager, never()).addCookie(any(), any(), any(), any());
    }

    @Test
    void 빈_비밀번호는_400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":\"me@test.com\",\"memberPw\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INVALID_INPUT.getErrorCode()));
    }

    @Test
    void 로그아웃은_세션을_지우고_쿠키_두_개를_지운다() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout").cookie(new Cookie("SESSION_ID", "s1")))
                .andExpect(status().isOk());
        verify(authService).logout("s1");
        verify(cookieManager).deleteCookie(any(), eq(AuthCookieManager.SESSION_ID));
        verify(cookieManager).deleteCookie(any(), eq(AuthCookieManager.ACCESS_TOKEN));
    }

    @Test
    void 인증번호_발송은_번호와_클라이언트_IP로() throws Exception {
        mockMvc.perform(post("/api/v1/auth/sms-codes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"01012345678\"}").with(r -> { r.setRemoteAddr("10.0.0.1"); return r; }))
                .andExpect(status().isOk());
        verify(phoneVerificationService).sendCode("01012345678", "10.0.0.1");
    }

    @Test
    void 인증번호가_틀리면_400() throws Exception {
        willThrow(new BusinessException(ErrorCode.VERIFY_CODE_MISMATCH)).given(phoneVerificationService).verify("01012345678", "000000");

        mockMvc.perform(post("/api/v1/auth/sms-codes/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"01012345678\",\"code\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.VERIFY_CODE_MISMATCH.getErrorCode()));
    }

    @Test
    void 메일_인증번호_발송과_확인() throws Exception {
        mockMvc.perform(post("/api/v1/auth/email-codes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@test.com\"}").with(r -> { r.setRemoteAddr("1.2.3.4"); return r; }))
                .andExpect(status().isOk());
        verify(emailVerificationService).sendCode("new@test.com", "1.2.3.4");

        mockMvc.perform(post("/api/v1/auth/email-codes/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@test.com\",\"code\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("이메일 인증이 완료되었습니다."));
        verify(emailVerificationService).verify("new@test.com", "123456");
    }

    @Test
    void 가입용_이메일은_소문자로_맞춘다() throws Exception {
        mockMvc.perform(post("/api/v1/auth/email-codes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\" New@Test.com \"}").with(r -> { r.setRemoteAddr("1.2.3.4"); return r; }))
                .andExpect(status().isOk());
        verify(emailVerificationService).sendCode("new@test.com", "1.2.3.4");

        mockMvc.perform(post("/api/v1/auth/email-codes/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"NEW@test.com\",\"code\":\"123456\"}"))
                .andExpect(status().isOk());
        verify(emailVerificationService).verify("new@test.com", "123456");
    }

    @Test
    void 영문이_아닌_글자가_든_이메일로는_가입할_수_없다() throws Exception {
        mockMvc.perform(post("/api/v1/auth/email-codes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"néw@test.com\"}"))
                .andExpect(status().isBadRequest());
        verify(emailVerificationService, never()).sendCode(any(), any());
    }

    @Test
    void 이메일_형식이_아니면_인증번호를_보내지_않는다() throws Exception {
        mockMvc.perform(post("/api/v1/auth/email-codes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-email\"}"))
                .andExpect(status().isBadRequest());
        verify(emailVerificationService, never()).sendCode(any(), any());
    }
}
