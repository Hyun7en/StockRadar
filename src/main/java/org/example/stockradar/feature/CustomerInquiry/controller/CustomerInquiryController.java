package org.example.stockradar.feature.CustomerInquiry.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.CustomerInquiry.dto.CustomerInquiryResponseDto;
import org.example.stockradar.feature.CustomerInquiry.dto.CustomerInquiryUserRequestDto;
import org.example.stockradar.feature.CustomerInquiry.service.CustomerInquiryService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 고객문의 접수 API (ADR 0008). 화면은 frontend/src/pages/InquiryPage */
@RestController
@RequiredArgsConstructor
public class CustomerInquiryController {

    private final CustomerInquiryService service;

    @PostMapping("/api/v1/inquiries")
    public ResponseEntity<ApiResponse<CustomerInquiryResponseDto>> submitCustomerInquiry(
            @Valid @RequestBody CustomerInquiryUserRequestDto requestDto,
            Authentication authentication) {
        if (authentication == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        CustomerInquiryResponseDto responseDto = service.saveCustomerInquiry(requestDto, authentication.getName());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(responseDto, "문의가 성공적으로 접수되었습니다."));
    }
}
