package org.example.stockradar.feature.inquiry.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.config.OpenApiConfig;
import org.example.stockradar.feature.inquiry.dto.MyInquiryDto;
import org.example.stockradar.feature.inquiry.dto.MyInquiryEditDto;
import org.example.stockradar.feature.inquiry.dto.MyInquirySummaryDto;
import org.example.stockradar.feature.inquiry.service.CustomerInquiryService;
import org.example.stockradar.global.response.ApiResponse;
import org.example.stockradar.global.response.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 내가 보낸 문의와 답변 (#342). 로그인한 본인 것만 다룬다. 비로그인은 SecurityConfig가 401로 막는다 */
@Tag(name = "고객문의")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/members/me/inquiries")
@RequiredArgsConstructor
public class MyInquiryController {

    private static final int PAGE_SIZE = 10;

    private final CustomerInquiryService service;

    @Operation(summary = "내 문의 목록 (최신순)", description = "답변도 들어 있다. category를 주면 그 분류만")
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<MyInquiryDto>>> getMyInquiries(@RequestParam(defaultValue = "0") int page,
                                                                                  @RequestParam(required = false) Integer category,
                                                                                  Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.of(
                service.getMyInquiries(authentication.getName(), category, PageRequest.of(Math.max(page, 0), PAGE_SIZE)))));
    }

    @Operation(summary = "새 답변의 수와 내가 문의한 분류")
    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<MyInquirySummaryDto>> getMyInquirySummary(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(service.getMySummary(authentication.getName())));
    }

    @Operation(summary = "답변 읽음", description = "새 답변 표시를 끄고 지금의 문의와 답변을 돌려준다")
    @PostMapping("/{inquiryId}/read")
    public ResponseEntity<ApiResponse<MyInquiryDto>> readMyInquiry(@PathVariable Long inquiryId, Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(service.readAnswer(inquiryId, authentication.getName())));
    }

    @Operation(summary = "내 문의 고치기", description = "답변이 온 뒤에는 409")
    @PutMapping("/{inquiryId}")
    public ResponseEntity<ApiResponse<MyInquiryDto>> editMyInquiry(@PathVariable Long inquiryId, @Valid @RequestBody MyInquiryEditDto requestDto,
                                                                   Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(service.editInquiry(inquiryId, requestDto, authentication.getName()), "문의를 고쳤습니다."));
    }

    @Operation(summary = "내 문의 취소", description = "문의를 지운다. 답변이 온 뒤에는 409")
    @DeleteMapping("/{inquiryId}")
    public ResponseEntity<ApiResponse<Void>> cancelMyInquiry(@PathVariable Long inquiryId, Authentication authentication) {
        service.cancelInquiry(inquiryId, authentication.getName());
        return ResponseEntity.ok(ApiResponse.ok(null, "문의를 취소했습니다."));
    }
}
