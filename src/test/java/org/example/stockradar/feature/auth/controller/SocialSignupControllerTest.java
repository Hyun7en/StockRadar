package org.example.stockradar.feature.auth.controller;

import jakarta.servlet.http.Cookie;
import org.example.stockradar.feature.auth.dto.SocialSignupResponse;
import org.example.stockradar.feature.auth.dto.ViewResponseDto;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.auth.service.SocialSignupService;
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 소셜 가입 API의 입력과 쿠키 (#320). 저장 규칙은 SocialSignupServiceTest */
class SocialSignupControllerTest {

    private static final Cookie TOKEN = new Cookie("SOCIAL_SIGNUP", "token-1");

    private final SocialSignupService service = mock(SocialSignupService.class);
    private final CustomUserDetailsService users = mock(CustomUserDetailsService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new SocialSignupController(service, users, new AuthCookieManager(false)))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    private ResultActions signUp(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/social-signup").cookie(TOKEN).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void 가입할_계정과_추천_닉네임을_준다() throws Exception {
        given(service.get("token-1")).willReturn(new SocialSignupResponse("discord", null, "회원123456"));

        mockMvc.perform(get("/api/v1/auth/social-signup").cookie(TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.provider").value("discord"))
                .andExpect(jsonPath("$.data.email").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.data.suggestedNickname").value("회원123456"));
    }

    @Test
    void 가입하면_로그인_쿠키를_주고_가입_쿠키를_지운다() throws Exception {
        given(service.signUp("token-1", "레이더")).willReturn(new SocialSignupService.SignedUp("new@test.com", "s1", true));
        given(users.getMe("new@test.com")).willReturn(new ViewResponseDto("new@test.com", "레이더", "MEMBER"));

        signUp("{\"nickname\":\"레이더\",\"agreed\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberId").value("new@test.com"))
                .andExpect(jsonPath("$.data.nickname").value("레이더"))
                .andExpect(jsonPath("$.data.role").value("MEMBER"))
                .andExpect(cookie().value("SESSION_ID", "s1"))
                .andExpect(cookie().maxAge("SESSION_ID", 1_209_600)) // 로그인 상태 유지를 골랐다
                .andExpect(cookie().maxAge("SOCIAL_SIGNUP", 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"nickname\":\"레이더\"}", "{\"nickname\":\"레이더\",\"agreed\":null}", "{\"nickname\":\"레이더\",\"agreed\":false}"})
    void 약관에_동의하지_않으면_400이고_가입하지_않는다(String body) throws Exception {
        signUp(body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(Matchers.containsString("이용약관에 동의")));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a", "관리자", "빈 칸", "열두글자를넘는닉네임입니다요"})
    void 닉네임_규칙에_맞지_않으면_400(String nickname) throws Exception {
        signUp("{\"nickname\":\"" + nickname + "\",\"agreed\":true}").andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void 닉네임이_겹치면_409이고_다시_가입할_수_있게_쿠키를_남긴다() throws Exception {
        given(service.signUp("token-1", "레이더")).willThrow(new BusinessException(ErrorCode.DUPLICATE_NICKNAME));

        signUp("{\"nickname\":\"레이더\",\"agreed\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.DUPLICATE_NICKNAME.getErrorCode()))
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    @Test
    void 쿠키가_없으면_다시_로그인하라고_안내한다() throws Exception {
        given(service.get(null)).willThrow(new BusinessException(ErrorCode.SOCIAL_SIGNUP_EXPIRED));

        mockMvc.perform(get("/api/v1/auth/social-signup")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.SOCIAL_SIGNUP_EXPIRED.getErrorCode()));
    }
}
