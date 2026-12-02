package org.example.stockradar.feature.auth.controller;

import org.example.stockradar.feature.auth.dto.MemberSignupDto;
import org.example.stockradar.feature.auth.service.MemberService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MemberApiControllerTest {

    private static final String BODY = "{\"memberId\":\"new@test.com\",\"memberPw\":\"pw1234\",\"userName\":\"새회원\",\"memberPhone\":\"01012345678\"}";

    private final MemberService memberService = mock(MemberService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new MemberApiController(memberService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 회원가입은_201() throws Exception {
        mockMvc.perform(post("/api/v1/members").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true));
        verify(memberService).signUp(new MemberSignupDto("new@test.com", "pw1234", "새회원", "01012345678"));
    }

    @Test
    void 이메일_형식이_아니면_400이고_가입하지_않는다() throws Exception {
        mockMvc.perform(post("/api/v1/members").contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("new@test.com", "not-email")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INVALID_INPUT.getErrorCode()));
        verifyNoInteractions(memberService);
    }

    @Test
    void 휴대폰_인증을_안_했으면_400() throws Exception {
        willThrow(new BusinessException(ErrorCode.PHONE_NOT_VERIFIED)).given(memberService).signUp(any());

        mockMvc.perform(post("/api/v1/members").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.PHONE_NOT_VERIFIED.getErrorCode()));
    }
}
