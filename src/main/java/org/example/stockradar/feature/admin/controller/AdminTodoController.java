package org.example.stockradar.feature.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.config.OpenApiConfig;
import org.example.stockradar.feature.admin.dto.AdminTodoDto;
import org.example.stockradar.feature.board.service.ReportService;
import org.example.stockradar.feature.inquiry.service.CustomerInquiryProcessingService;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 헤더의 관리자 캐릭터가 쓴다 (#389). /api/v1/admin/** 은 SecurityConfig가 ADMIN만 들여보낸다 */
@Tag(name = "관리자 할 일", description = "처리할 문의와 신고의 수 (ADMIN 권한 필요)")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequiredArgsConstructor
public class AdminTodoController {

    private final CustomerInquiryProcessingService inquiryService;
    private final ReportService reportService;

    @Operation(summary = "답하지 않은 문의와 처리하지 않은 신고의 수")
    @GetMapping("/api/v1/admin/todo")
    public ResponseEntity<ApiResponse<AdminTodoDto>> getTodo() {
        return ResponseEntity.ok(ApiResponse.ok(new AdminTodoDto(inquiryService.countWaiting(), reportService.countOpenTargets())));
    }
}
