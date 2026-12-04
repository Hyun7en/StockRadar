package org.example.stockradar.feature.auth.controller;

import org.example.stockradar.feature.auth.service.AccountRecoveryService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountRecoveryControllerTest {

    private final AccountRecoveryService service = mock(AccountRecoveryService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new AccountRecoveryController(service))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    private org.springframework.test.web.servlet.ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void 아이디_찾기는_가린_아이디_목록() throws Exception {
        given(service.findMaskedIds("01011112222")).willReturn(List.of("ab****@test.com"));

        postJson("/api/v1/auth/find-id", "{\"phone\":\"01011112222\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0]").value("ab****@test.com"));
    }

    @Test
    void 인증_전_아이디_찾기는_400_ERR_025() throws Exception {
        willThrow(new BusinessException(ErrorCode.PHONE_NOT_VERIFIED)).given(service).findMaskedIds("01011112222");

        postJson("/api/v1/auth/find-id", "{\"phone\":\"01011112222\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("ERR-025"));
    }

    @Test
    void 재설정_메일은_가입_여부와_무관하게_같은_응답() throws Exception {
        postJson("/api/v1/auth/password-reset-mails", "{\"email\":\"me@test.com\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("입력하신 이메일이 가입되어 있다면 비밀번호 재설정 링크를 보냈습니다. 10분 안에 진행해주세요."));
        verify(service).sendResetMail(eq("me@test.com"), any());
    }

    @Test
    void 이메일_형식이_아니면_400() throws Exception {
        postJson("/api/v1/auth/password-reset-mails", "{\"email\":\"not-email\"}").andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void 비밀번호_재설정() throws Exception {
        postJson("/api/v1/auth/password-reset", "{\"token\":\"tok\",\"newPassword\":\"newpw123\"}")
                .andExpect(status().isOk());
        verify(service).resetPassword("tok", "newpw123");
    }

    @Test
    void 만료된_링크는_400_ERR_030() throws Exception {
        willThrow(new BusinessException(ErrorCode.INVALID_RESET_TOKEN)).given(service).resetPassword("old", "newpw123");

        postJson("/api/v1/auth/password-reset", "{\"token\":\"old\",\"newPassword\":\"newpw123\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("ERR-030"));
    }

    @Test
    void 새_비밀번호가_규칙에_맞지_않으면_400() throws Exception {
        postJson("/api/v1/auth/password-reset", "{\"token\":\"tok\",\"newPassword\":\"short\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("8~72자")));
        verifyNoInteractions(service);
    }
}
