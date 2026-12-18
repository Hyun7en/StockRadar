package org.example.stockradar.feature.customerInquiryprocessing.controller;

import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.customerInquiryprocessing.service.CustomerInquiryProcessingService;
import org.example.stockradar.feature.customerInquiryprocessing.dto.CustomerInquiryProcessingResponseDto;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CustomerInquiryProcessingControllerTest {

    private final CustomerInquiryProcessingService service = mock(CustomerInquiryProcessingService.class);
    private final CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new CustomerInquiryProcessingController(service, userDetailsService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void loginAs(String memberId, String role) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(memberId, null, List.of()));
        given(userDetailsService.getMemberRole(memberId)).willReturn(role);
    }

    @Test
    void 관리자가_아니면_403() throws Exception {
        loginAs("user1", "USER");
        mockMvc.perform(get("/api/v1/admin/inquiries"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.FORBIDDEN.getErrorCode()));
    }

    @Test
    void 비로그인이면_401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/inquiries"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 관리자_목록조회는_data에_목록을_담는다() throws Exception {
        loginAs("admin", "ADMIN");
        given(service.getInqueryList()).willReturn(List.of(
                CustomerInquiryProcessingResponseDto.builder().inquiryId(3L).inquiryTitle("문의").build()));

        mockMvc.perform(get("/api/v1/admin/inquiries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].inquiryId").value(3));
    }

    @Test
    void 없는_문의_상세는_404() throws Exception {
        loginAs("admin", "ADMIN");
        given(service.getInquiryById(99L)).willThrow(new BusinessException(ErrorCode.INQUIRY_NOT_FOUND));

        mockMvc.perform(get("/api/v1/admin/inquiries/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INQUIRY_NOT_FOUND.getErrorCode()));
    }

    @Test
    void 서비스에서_예상못한_예외가_나면_404가_아니라_500() throws Exception {
        loginAs("admin", "ADMIN");
        given(service.getInqueryList()).willThrow(new IllegalStateException("DB down"));
        mockMvc.perform(get("/api/v1/admin/inquiries"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INTERNAL_SERVER_ERROR.getErrorCode()));
    }

    private static final String ANSWER = "{\"processingTitle\":\"답변\",\"processingContent\":\"내용\"}";

    @Test
    void 관리자가_답변을_등록한다() throws Exception {
        loginAs("admin", "ADMIN");
        given(service.processInquiry(eq(3L), any())).willReturn(true);

        mockMvc.perform(post("/api/v1/admin/inquiries/3/answer").contentType(MediaType.APPLICATION_JSON).content(ANSWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mailSent").value(true))
                .andExpect(jsonPath("$.message").value("답변을 등록했습니다."));
        verify(service).processInquiry(eq(3L), argThat(r -> "답변".equals(r.getProcessingTitle()) && "내용".equals(r.getProcessingContent())));
    }

    @Test
    void 메일이_실패해도_답변은_등록되고_실패를_알린다() throws Exception {
        loginAs("admin", "ADMIN");
        given(service.processInquiry(eq(3L), any())).willReturn(false);

        mockMvc.perform(post("/api/v1/admin/inquiries/3/answer").contentType(MediaType.APPLICATION_JSON).content(ANSWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mailSent").value(false))
                .andExpect(jsonPath("$.message").value("답변은 등록했지만 문의자에게 메일을 보내지 못했습니다."));
    }

    @Test
    void 이미_답변한_문의는_409() throws Exception {
        loginAs("admin", "ADMIN");
        willThrow(new BusinessException(ErrorCode.INQUIRY_ALREADY_ANSWERED)).given(service).processInquiry(eq(3L), any());

        mockMvc.perform(post("/api/v1/admin/inquiries/3/answer").contentType(MediaType.APPLICATION_JSON).content(ANSWER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INQUIRY_ALREADY_ANSWERED.getErrorCode()));
    }

    @Test
    void 빈_답변은_400() throws Exception {
        loginAs("admin", "ADMIN");

        mockMvc.perform(post("/api/v1/admin/inquiries/3/answer").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"processingTitle\":\"\",\"processingContent\":\"내용\"}"))
                .andExpect(status().isBadRequest());
        verify(service, never()).processInquiry(any(), any());
    }

    @Test
    void 회원은_답변할_수_없다() throws Exception {
        loginAs("user1", "MEMBER");

        mockMvc.perform(post("/api/v1/admin/inquiries/3/answer").contentType(MediaType.APPLICATION_JSON).content(ANSWER))
                .andExpect(status().isForbidden());
        verify(service, never()).processInquiry(any(), any());
    }
}
