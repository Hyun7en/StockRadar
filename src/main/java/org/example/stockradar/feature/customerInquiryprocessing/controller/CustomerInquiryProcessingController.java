package org.example.stockradar.feature.customerInquiryprocessing.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.example.stockradar.config.OpenApiConfig;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.customerInquiryprocessing.dto.CustomerInquiryProcessingRequestDto;
import org.example.stockradar.feature.customerInquiryprocessing.dto.InquiryAnswerResultDto;
import org.example.stockradar.feature.customerInquiryprocessing.dto.CustomerInquiryProcessingResponseDto;
import org.example.stockradar.feature.customerInquiryprocessing.service.CustomerInquiryProcessingService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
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
    @Operation(summary = "문의 목록")
    @GetMapping("/api/v1/admin/inquiries")
    public ResponseEntity<ApiResponse<List<CustomerInquiryProcessingResponseDto>>> getApiCustomerInquiryProcessing() {
        requireAdmin();
        return ResponseEntity.ok(ApiResponse.ok(service.getInqueryList()));
    }

    @Operation(summary = "문의 상세")
    @GetMapping("/api/v1/admin/inquiries/{inquiryId}")
    public ResponseEntity<ApiResponse<CustomerInquiryProcessingResponseDto>> getApiCustomerInquiryDetail(@PathVariable Long inquiryId) {
        requireAdmin();
        return ResponseEntity.ok(ApiResponse.ok(service.getInquiryById(inquiryId)));
    }

    @Operation(summary = "문의 답변 (답변 메일 발송)")
    @PostMapping("/api/v1/admin/inquiries/{inquiryId}/answer")
    public ResponseEntity<ApiResponse<InquiryAnswerResultDto>> answerInquiry(@PathVariable Long inquiryId,
                                                           @Valid @RequestBody CustomerInquiryProcessingRequestDto requestDto) {
        requireAdmin();
        boolean mailSent = service.processInquiry(inquiryId, requestDto);
        return ResponseEntity.ok(ApiResponse.ok(new InquiryAnswerResultDto(mailSent),
                mailSent ? "답변을 등록했습니다." : "답변은 등록했지만 문의자에게 메일을 보내지 못했습니다."));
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
