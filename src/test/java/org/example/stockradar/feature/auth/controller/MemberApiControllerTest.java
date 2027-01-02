package org.example.stockradar.feature.auth.controller;

import org.example.stockradar.feature.auth.dto.MemberCountsDto;
import org.example.stockradar.feature.auth.dto.MemberSignupDto;
import org.example.stockradar.feature.auth.dto.ProfileResponse;
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.example.stockradar.feature.auth.service.MemberService;
import org.example.stockradar.feature.auth.service.MemberWithdrawalService;
import org.example.stockradar.feature.auth.service.SocialLinkIntentStore;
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

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MemberApiControllerTest {

    private static final String BODY = "{\"memberId\":\"new@test.com\",\"memberPw\":\"pw123456\",\"nickname\":\"새회원\",\"memberPhone\":\"01012345678\",\"agreed\":true}";

    private final MemberService memberService = mock(MemberService.class);
    private final MemberWithdrawalService withdrawalService = mock(MemberWithdrawalService.class);
    private final SocialLinkIntentStore linkIntents = mock(SocialLinkIntentStore.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new MemberApiController(memberService, withdrawalService, linkIntents, new AuthCookieManager(false)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 회원가입은_201() throws Exception {
        mockMvc.perform(post("/api/v1/members").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true));
        verify(memberService).signUp(new MemberSignupDto("new@test.com", "pw123456", "새회원", "01012345678", true));
    }

    @Test
    void 아이디는_소문자로_저장한다() throws Exception {
        mockMvc.perform(post("/api/v1/members").contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("new@test.com", "New@Test.com")))
                .andExpect(status().isCreated());
        verify(memberService).signUp(new MemberSignupDto("new@test.com", "pw123456", "새회원", "01012345678", true));
    }

    @Test
    void 아이디_칸보다_긴_이메일은_400이고_인증을_쓰지_않는다() throws Exception {
        mockMvc.perform(post("/api/v1/members").contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("new@test.com", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa@test.com")))  // 51자
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INVALID_INPUT.getErrorCode()));
        verifyNoInteractions(memberService);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", ",\"agreed\":null", ",\"agreed\":false"})
    void 약관에_동의하지_않으면_400이고_가입하지_않는다(String agreed) throws Exception {
        mockMvc.perform(post("/api/v1/members").contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace(",\"agreed\":true", agreed)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("이용약관에 동의")));
        verifyNoInteractions(memberService);
    }

    @Test
    void 이메일_형식이_아니면_400이고_가입하지_않는다() throws Exception {
        mockMvc.perform(post("/api/v1/members").contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("new@test.com", "not-email")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INVALID_INPUT.getErrorCode()));
        verifyNoInteractions(memberService);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"short1a", "onlyletters", "12345678", "has space1", "한글비밀번호1a",
            "a1aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void 비밀번호_규칙에_맞지_않으면_400이고_가입하지_않는다(String pw) throws Exception {
        mockMvc.perform(post("/api/v1/members").contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("pw123456", pw)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("8~72자")));
        verifyNoInteractions(memberService);
    }

    @Test
    void 휴대폰_인증을_안_했으면_400() throws Exception {
        willThrow(new BusinessException(ErrorCode.PHONE_NOT_VERIFIED)).given(memberService).signUp(any());

        mockMvc.perform(post("/api/v1/members").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.PHONE_NOT_VERIFIED.getErrorCode()));
    }

    private final UsernamePasswordAuthenticationToken me = new UsernamePasswordAuthenticationToken("me@test.com", null, List.of());

    @Test
    void 내_정보_조회() throws Exception {
        given(memberService.getProfile("me@test.com")).willReturn(new ProfileResponse("me@test.com", "나", "01012345678", List.of("discord"), true, null, false, false));

        mockMvc.perform(get("/api/v1/members/me").principal(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("나"))
                .andExpect(jsonPath("$.data.memberPhone").value("01012345678"))
                .andExpect(jsonPath("$.data.linkedProviders[0]").value("discord"))
                .andExpect(jsonPath("$.data.hasPassword").value(true));
    }

    @Test
    void 헤더에_보일_숫자를_준다() throws Exception {
        given(memberService.getCounts("me@test.com")).willReturn(new MemberCountsDto(4, 2, 3, 1));

        mockMvc.perform(get("/api/v1/members/me/counts").principal(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tracked").value(4))
                .andExpect(jsonPath("$.data.inStock").value(2))
                .andExpect(jsonPath("$.data.boards").value(3))
                .andExpect(jsonPath("$.data.comments").value(1));
        mockMvc.perform(get("/api/v1/members/me/counts")).andExpect(status().isUnauthorized());
    }

    @Test
    void 내_정보_수정은_수정된_정보를_돌려준다() throws Exception {
        given(memberService.updateProfile(eq("me@test.com"), any())).willReturn(new ProfileResponse("me@test.com", "새이름", null, List.of(), true, null, false, false));

        mockMvc.perform(patch("/api/v1/members/me").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"새이름\",\"memberPhone\":\"\"}").principal(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("새이름"))
                .andExpect(jsonPath("$.message").value("회원정보가 수정되었습니다."));
        verify(memberService).updateProfile(eq("me@test.com"), argThat(r -> "새이름".equals(r.nickname()) && "".equals(r.memberPhone())));
    }

    @Test
    void 닉네임이_비면_400() throws Exception {
        mockMvc.perform(patch("/api/v1/members/me").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\" \",\"memberPhone\":null}").principal(me))
                .andExpect(status().isBadRequest());
        verify(memberService, never()).updateProfile(any(), any());
    }

    @Test
    void 비로그인_내_정보는_401() throws Exception {
        mockMvc.perform(get("/api/v1/members/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.UNAUTHORIZED.getErrorCode()));
    }

    @Test
    void 소셜_연결을_시작하면_연결_쿠키와_제공자_인증_주소를_준다() throws Exception {
        given(linkIntents.create("me@test.com")).willReturn("link-token");

        mockMvc.perform(post("/api/v1/members/me/social-links/discord").principal(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authorizationUrl").value("/oauth2/authorization/discord"))
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.startsWith("OAUTH_LINK=link-token"),
                        org.hamcrest.Matchers.containsString("HttpOnly"))));
    }

    @Test
    void 모르는_제공자는_400_비로그인은_401() throws Exception {
        mockMvc.perform(post("/api/v1/members/me/social-links/kakao").principal(me))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/members/me/social-links/discord"))
                .andExpect(status().isUnauthorized());
        verify(linkIntents, never()).create(any());
    }

    @Test
    void 비밀번호를_바꿀_때_지금_쓰는_세션을_넘긴다() throws Exception {
        mockMvc.perform(put("/api/v1/members/me/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"old-pw12\",\"newPassword\":\"new-pw12\"}")
                        .cookie(new Cookie("SESSION_ID", "this-session")).principal(me))
                .andExpect(status().isOk());
        verify(memberService).changePassword("me@test.com", "old-pw12", "new-pw12", "this-session");
    }

    @Test
    void 새_비밀번호가_규칙에_맞지_않거나_비로그인이면_바꾸지_않는다() throws Exception {
        mockMvc.perform(put("/api/v1/members/me/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"old-pw12\",\"newPassword\":\"short\"}").principal(me))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/members/me/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"old-pw12\",\"newPassword\":\"new-pw12\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(memberService);
    }

    @Test
    void 소셜_연결을_해제하면_남은_연결을_돌려준다() throws Exception {
        given(memberService.unlinkSocial("me@test.com", "discord")).willReturn(new ProfileResponse("me@test.com", "나", null, List.of("google"), false, null, false, false));

        mockMvc.perform(delete("/api/v1/members/me/social-links/discord").principal(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.linkedProviders[0]").value("google"));
        mockMvc.perform(delete("/api/v1/members/me/social-links/kakao").principal(me))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INVALID_INPUT.getErrorCode()));
    }

    @Test
    void 탈퇴하면_로그인_쿠키를_지운다() throws Exception {
        mockMvc.perform(delete("/api/v1/members/me").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"my-pw12\"}").principal(me))
                .andExpect(status().isOk())
                .andExpect(cookie().maxAge("SESSION_ID", 0));
        verify(withdrawalService).withdraw("me@test.com", "my-pw12", false); // 값을 보내지 않으면 디스코드 서버에는 남는다 (#368)

        mockMvc.perform(delete("/api/v1/members/me").contentType(MediaType.APPLICATION_JSON).content("{\"password\":null,\"leaveDiscordServer\":true}").principal(me))
                .andExpect(status().isOk());
        verify(withdrawalService).withdraw("me@test.com", null, true);
    }

    @Test
    void 비밀번호가_틀려_탈퇴하지_못하면_로그인은_그대로다() throws Exception {
        willThrow(new BusinessException(ErrorCode.PASSWORD_MISMATCH)).given(withdrawalService).withdraw(any(), any(), anyBoolean());

        mockMvc.perform(delete("/api/v1/members/me").contentType(MediaType.APPLICATION_JSON).content("{\"password\":null}").principal(me))
                .andExpect(status().isBadRequest())
                .andExpect(cookie().doesNotExist("SESSION_ID"));
        mockMvc.perform(delete("/api/v1/members/me").contentType(MediaType.APPLICATION_JSON).content("{\"password\":null}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 비밀번호_만들기와_고칠_때_확인은_로그인한_본인에게만_적용한다() throws Exception {
        String create = "{\"code\":\"123456\",\"newPassword\":\"new-pw12\"}";
        given(memberService.setConfirmWrites("me@test.com", true, null))
                .willReturn(new ProfileResponse("me@test.com", "나", null, List.of(), true, null, true, false));

        mockMvc.perform(post("/api/v1/members/me/password-codes").principal(me)).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/members/me/password").contentType(MediaType.APPLICATION_JSON).content(create)
                        .cookie(new Cookie("SESSION_ID", "this-session")).principal(me))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/members/me/write-confirm").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}").principal(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.confirmWrites").value(true));

        verify(memberService).sendPasswordCode("me@test.com");
        verify(memberService).createPassword("me@test.com", "123456", "new-pw12", "this-session");
        verify(memberService).setConfirmWrites("me@test.com", true, null);
        verifyNoMoreInteractions(memberService);

        mockMvc.perform(post("/api/v1/members/me/password-codes")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/members/me/password").contentType(MediaType.APPLICATION_JSON).content(create)).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/members/me/write-confirm").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isUnauthorized());
        // 규칙에 맞지 않는 새 비밀번호와 켤지 끌지 없는 요청
        mockMvc.perform(post("/api/v1/members/me/password").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"123456\",\"newPassword\":\"short\"}").principal(me))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/members/me/write-confirm").contentType(MediaType.APPLICATION_JSON).content("{}").principal(me))
                .andExpect(status().isBadRequest());
        verifyNoMoreInteractions(memberService);
    }
}
