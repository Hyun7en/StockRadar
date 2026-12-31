package org.example.stockradar.feature.board.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.config.OpenApiConfig;
import org.example.stockradar.feature.board.dto.HandledReportDto;
import org.example.stockradar.feature.board.dto.ReportResolveRequestDto;
import org.example.stockradar.feature.board.dto.ReportedPostDto;
import org.example.stockradar.feature.board.entity.ReportTarget;
import org.example.stockradar.feature.board.service.ReportService;
import org.example.stockradar.global.response.ApiResponse;
import org.example.stockradar.global.response.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자의 신고 목록과 처리 (#265). /api/v1/admin/** 은 SecurityConfig가 ADMIN만 들여보낸다 */
@Tag(name = "관리자 신고", description = "신고 목록과 처리 (ADMIN 권한 필요)")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class ReportAdminController {

    private static final int PAGE_SIZE = 10;

    private final ReportService reportService;

    @Operation(summary = "처리하지 않은 신고 목록 (최근 신고순)", description = "같은 글이나 댓글의 신고를 묶는다")
    @GetMapping("/reports")
    public ResponseEntity<ApiResponse<PageResponse<ReportedPostDto>>> getReports(@RequestParam(defaultValue = "0") int page) {
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.of(reportService.findOpenReports(PageRequest.of(Math.max(page, 0), PAGE_SIZE)))));
    }

    @Operation(summary = "처리한 신고와 관리자가 지운 글과 댓글 (최근에 처리한 순)", description = "같은 글이나 댓글은 한 줄이고 마지막 결과를 준다. 신고 없이 지운 것은 result가 null이다")
    @GetMapping("/reports/done")
    public ResponseEntity<ApiResponse<PageResponse<HandledReportDto>>> getHandledReports(@RequestParam(defaultValue = "0") int page) {
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.of(reportService.findHandledReports(PageRequest.of(Math.max(page, 0), PAGE_SIZE)))));
    }

    @Operation(summary = "글 신고 처리", description = "DELETED는 글을 지우고 KEPT는 그대로 둔다. 이미 처리했으면 409, 글이 지워졌으면 404")
    @PostMapping("/boards/{boardId}/reports/resolve")
    public ResponseEntity<ApiResponse<Void>> resolveBoard(@PathVariable Long boardId, @Valid @RequestBody ReportResolveRequestDto request) {
        reportService.resolve(ReportTarget.board(boardId), request.result());
        return ResponseEntity.ok(ApiResponse.ok(null, "신고를 처리했습니다."));
    }

    @Operation(summary = "댓글 신고 처리", description = "DELETED는 댓글을 지우고 KEPT는 그대로 둔다. 이미 처리했으면 409, 댓글이 지워졌으면 404")
    @PostMapping("/comments/{commentId}/reports/resolve")
    public ResponseEntity<ApiResponse<Void>> resolveComment(@PathVariable Long commentId, @Valid @RequestBody ReportResolveRequestDto request) {
        reportService.resolve(ReportTarget.comment(commentId), request.result());
        return ResponseEntity.ok(ApiResponse.ok(null, "신고를 처리했습니다."));
    }
}
