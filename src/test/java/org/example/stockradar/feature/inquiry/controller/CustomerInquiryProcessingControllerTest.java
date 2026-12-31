package org.example.stockradar.feature.inquiry.controller;

import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.inquiry.service.CustomerInquiryProcessingService;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryProcessingResponseDto;
import org.example.stockradar.feature.inquiry.dto.InquiryAnswerDto;
import org.example.stockradar.feature.inquiry.dto.InquiryAnswerEditDto;
import org.example.stockradar.feature.inquiry.dto.InquiryCountsDto;
import org.example.stockradar.feature.inquiry.entity.InquiryMailStatus;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
        given(service.getInquiryList()).willReturn(List.of(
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
        given(service.getInquiryList()).willThrow(new IllegalStateException("DB down"));
        mockMvc.perform(get("/api/v1/admin/inquiries"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INTERNAL_SERVER_ERROR.getErrorCode()));
    }

    private static final String ANSWER = "{\"processingContent\":\"내용\",\"inquiryUpdatedAt\":\"2026-12-31T09:00:00.123456\"}";

    private static CustomerInquiryProcessingResponseDto answered(InquiryMailStatus mailStatus) {
        return CustomerInquiryProcessingResponseDto.builder().inquiryId(3L).inquiryStatus(1)
                .answer(new InquiryAnswerDto("내용", LocalDateTime.of(2026, 12, 31, 9, 0), null, mailStatus)).build();
    }

    @Test
    void 관리자가_답변을_등록하면_메일을_보내는_중인_답변을_돌려준다() throws Exception {
        loginAs("admin", "ADMIN");
        given(service.processInquiry(eq(3L), any())).willReturn(answered(InquiryMailStatus.SENDING));

        mockMvc.perform(post("/api/v1/admin/inquiries/3/answer").contentType(MediaType.APPLICATION_JSON).content(ANSWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer.mailStatus").value("SENDING"))
                .andExpect(jsonPath("$.data.answer.content").value("내용"))
                .andExpect(jsonPath("$.message").value("답변을 등록했습니다."));
        verify(service).processInquiry(eq(3L), argThat(r -> "내용".equals(r.getProcessingContent())
                && LocalDateTime.of(2026, 12, 31, 9, 0, 0, 123456000).equals(r.getInquiryUpdatedAt())));
    }

    @Test
    void 처리한_문의_목록과_개수는_문의_번호로_읽히지_않고_쪽은_10개씩이다() throws Exception {
        loginAs("admin", "ADMIN");
        given(service.getAnsweredInquiries(any())).willReturn(new PageImpl<>(List.of(answered(null)), PageRequest.of(2, 10), 21));
        given(service.getCounts()).willReturn(new InquiryCountsDto(5, 1));

        mockMvc.perform(get("/api/v1/admin/inquiries/answered?page=2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].inquiryId").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(3));
        mockMvc.perform(get("/api/v1/admin/inquiries/answered?page=-1")).andExpect(status().isOk());
        verify(service).getAnsweredInquiries(PageRequest.of(2, 10));
        verify(service).getAnsweredInquiries(PageRequest.of(0, 10));
        mockMvc.perform(get("/api/v1/admin/inquiries/counts")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.waiting").value(5))
                .andExpect(jsonPath("$.data.mailFailed").value(1));
    }

    @Test
    void 못_보낸_메일을_다시_보내고_보낼_수_없으면_409() throws Exception {
        loginAs("admin", "ADMIN");
        given(service.resendMail(3L)).willReturn(answered(InquiryMailStatus.SENDING));
        given(service.resendMail(4L)).willThrow(new BusinessException(ErrorCode.INQUIRY_MAIL_NOT_FAILED));

        mockMvc.perform(post("/api/v1/admin/inquiries/3/answer/mail")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer.mailStatus").value("SENDING"));
        mockMvc.perform(post("/api/v1/admin/inquiries/4/answer/mail")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INQUIRY_MAIL_NOT_FAILED.getErrorCode()));
    }

    @Test
    void 새_주소도_관리자만_쓴다() throws Exception {
        for (RequestBuilder request : List.of(get("/api/v1/admin/inquiries/answered"), get("/api/v1/admin/inquiries/counts"),
                post("/api/v1/admin/inquiries/3/answer/mail"),
                put("/api/v1/admin/inquiries/3/answer").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"고침\"}"))) {
            SecurityContextHolder.clearContext();
            mockMvc.perform(request).andExpect(status().isUnauthorized());
            loginAs("user1", "MEMBER");
            mockMvc.perform(request).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    void 답변을_고치고_빈_답변이나_255자를_넘으면_400() throws Exception {
        loginAs("admin", "ADMIN");
        given(service.editAnswer(3L, new InquiryAnswerEditDto("고친 답변"))).willReturn(answered(null));

        mockMvc.perform(put("/api/v1/admin/inquiries/3/answer").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"고친 답변\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.inquiryId").value(3));
        for (String content : List.of(" ", "가".repeat(256))) {
            mockMvc.perform(put("/api/v1/admin/inquiries/3/answer").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"" + content + "\"}"))
                    .andExpect(status().isBadRequest());
        }
        verify(service, times(1)).editAnswer(any(), any());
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
                        .content("{\"processingContent\":\" \"}"))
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
