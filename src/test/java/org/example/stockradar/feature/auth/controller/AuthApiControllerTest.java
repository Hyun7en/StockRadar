package org.example.stockradar.feature.auth.controller;

import org.example.stockradar.feature.auth.jwt.AuthCookieManager;
import org.example.stockradar.feature.auth.jwt.JwtTokenProvider;
import org.example.stockradar.feature.auth.jwt.RefreshTokenRedisService;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthApiControllerTest {

    private final CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthApiController(userDetailsService,
                        mock(JwtTokenProvider.class), mock(RefreshTokenRedisService.class), mock(AuthCookieManager.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 비로그인이면_401이_아니라_GUEST() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("GUEST"))
                .andExpect(jsonPath("$.data.memberId").doesNotExist());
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
}
