package org.example.stockradar.feature.CustomerInquiry.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.example.stockradar.config.OpenApiConfig;
import org.springframework.web.bind.annotation.ResponseStatus;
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
@Tag(name = "고객문의", description = "문의 접수 (로그인 필요)")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequiredArgsConstructor
public class CustomerInquiryController {

    private final CustomerInquiryService service;

    @Operation(summary = "고객문의 접수")
    @ResponseStatus(HttpStatus.CREATED) // 문서에 201로 보이게 (실제 상태는 ResponseEntity가 정함)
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
