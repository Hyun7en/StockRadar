package org.example.stockradar.feature.customerInquiryprocessing.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.customerInquiryprocessing.dto.CustomerInquiryProcessingRequestDto;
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
@RestController
@RequiredArgsConstructor
public class CustomerInquiryProcessingController {
    private final CustomerInquiryProcessingService service;
    private final CustomUserDetailsService customUserDetailsService;
    @GetMapping("/api/v1/admin/inquiries")
    public ResponseEntity<ApiResponse<List<CustomerInquiryProcessingResponseDto>>> getApiCustomerInquiryProcessing() {
        requireAdmin();
        return ResponseEntity.ok(ApiResponse.ok(service.getInqueryList()));
    }

    @GetMapping("/api/v1/admin/inquiries/{inquiryId}")
    public ResponseEntity<ApiResponse<CustomerInquiryProcessingResponseDto>> getApiCustomerInquiryDetail(@PathVariable Long inquiryId) {
        requireAdmin();
        return ResponseEntity.ok(ApiResponse.ok(service.getInquiryById(inquiryId)));
    }

    @PostMapping("/api/v1/admin/inquiries/{inquiryId}/answer")
    public ResponseEntity<ApiResponse<Void>> answerInquiry(@PathVariable Long inquiryId,
                                                           @Valid @RequestBody CustomerInquiryProcessingRequestDto requestDto) {
        requireAdmin();
        service.processInquiry(inquiryId, requestDto);
        return ResponseEntity.ok(ApiResponse.ok(null, "답변을 등록했습니다."));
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
