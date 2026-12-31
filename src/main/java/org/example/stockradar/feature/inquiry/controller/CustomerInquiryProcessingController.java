package org.example.stockradar.feature.inquiry.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.example.stockradar.config.OpenApiConfig;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryProcessingRequestDto;
import org.example.stockradar.feature.inquiry.dto.InquiryAnswerEditDto;
import org.example.stockradar.feature.inquiry.dto.InquiryCountsDto;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryProcessingResponseDto;
import org.example.stockradar.feature.inquiry.service.CustomerInquiryProcessingService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.example.stockradar.global.response.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@Tag(name = "관리자 문의", description = "문의 목록·상세·답변 (ADMIN 권한 필요)")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequiredArgsConstructor
public class CustomerInquiryProcessingController {
    private final CustomerInquiryProcessingService service;
    private final CustomUserDetailsService customUserDetailsService;

    /** 신고 목록과 같다 */
    private static final int PAGE_SIZE = 10;

    @Operation(summary = "답변하지 않은 문의 목록")
    @GetMapping("/api/v1/admin/inquiries")
    public ResponseEntity<ApiResponse<List<CustomerInquiryProcessingResponseDto>>> getApiCustomerInquiryProcessing() {
        requireAdmin();
        return ResponseEntity.ok(ApiResponse.ok(service.getInquiryList()));
    }

    @Operation(summary = "답변한 문의 목록 (최근 답변순)")
    @GetMapping("/api/v1/admin/inquiries/answered")
    public ResponseEntity<ApiResponse<PageResponse<CustomerInquiryProcessingResponseDto>>> getAnsweredInquiries(@RequestParam(defaultValue = "0") int page) {
        requireAdmin();
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.of(service.getAnsweredInquiries(PageRequest.of(Math.max(page, 0), PAGE_SIZE)))));
    }

    @Operation(summary = "답변할 문의와 메일을 못 보낸 답변의 수")
    @GetMapping("/api/v1/admin/inquiries/counts")
    public ResponseEntity<ApiResponse<InquiryCountsDto>> getInquiryCounts() {
        requireAdmin();
        return ResponseEntity.ok(ApiResponse.ok(service.getCounts()));
    }

    @Operation(summary = "문의 상세")
    @GetMapping("/api/v1/admin/inquiries/{inquiryId}")
    public ResponseEntity<ApiResponse<CustomerInquiryProcessingResponseDto>> getApiCustomerInquiryDetail(@PathVariable Long inquiryId) {
        requireAdmin();
        return ResponseEntity.ok(ApiResponse.ok(service.getInquiryById(inquiryId)));
    }

    @Operation(summary = "문의 답변", description = "답변을 저장하고 바로 답한다. 메일은 뒤에서 보내고 결과는 문의 상세의 answer.mailStatus에 남는다. 그사이 문의가 바뀌었으면 409")
    @PostMapping("/api/v1/admin/inquiries/{inquiryId}/answer")
    public ResponseEntity<ApiResponse<CustomerInquiryProcessingResponseDto>> answerInquiry(@PathVariable Long inquiryId,
                                                           @Valid @RequestBody CustomerInquiryProcessingRequestDto requestDto) {
        requireAdmin();
        return ResponseEntity.ok(ApiResponse.ok(service.processInquiry(inquiryId, requestDto), "답변을 등록했습니다."));
    }

    @Operation(summary = "답변 고치기", description = "문의한 사람에게 새 답변으로 다시 보인다. 메일은 보내지 않는다")
    @PutMapping("/api/v1/admin/inquiries/{inquiryId}/answer")
    public ResponseEntity<ApiResponse<CustomerInquiryProcessingResponseDto>> editInquiryAnswer(@PathVariable Long inquiryId,
                                                               @Valid @RequestBody InquiryAnswerEditDto requestDto) {
        requireAdmin();
        return ResponseEntity.ok(ApiResponse.ok(service.editAnswer(inquiryId, requestDto), "답변을 고쳤습니다."));
    }

    @Operation(summary = "답변 메일 다시 보내기", description = "못 보낸 메일(mailStatus가 FAILED)만 다시 보낸다. 아니면 409")
    @PostMapping("/api/v1/admin/inquiries/{inquiryId}/answer/mail")
    public ResponseEntity<ApiResponse<CustomerInquiryProcessingResponseDto>> resendAnswerMail(@PathVariable Long inquiryId) {
        requireAdmin();
        return ResponseEntity.ok(ApiResponse.ok(service.resendMail(inquiryId), "메일을 다시 보냅니다."));
    }

    private void requireAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (!"ADMIN".equals(customUserDetailsService.getMemberRole(auth.getName()))) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }
}
