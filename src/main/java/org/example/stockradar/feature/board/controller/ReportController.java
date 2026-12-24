package org.example.stockradar.feature.board.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.config.OpenApiConfig;
import org.example.stockradar.feature.board.dto.ReportRequestDto;
import org.example.stockradar.feature.board.entity.ReportTarget;
import org.example.stockradar.feature.board.service.ReportService;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 글과 댓글 신고 (#265). 비회원도 한다 */
@Tag(name = "신고", description = "비회원과 회원 모두. 같은 글이나 댓글은 한 번만")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    @Operation(summary = "글 신고 (자기 글은 신고할 수 없다)")
    @ResponseStatus(HttpStatus.CREATED) // 문서에 201로 보이게 (실제 상태는 ResponseEntity가 정함)
    @PostMapping("/boards/{boardId}/reports")
    public ResponseEntity<ApiResponse<Void>> reportBoard(@PathVariable Long boardId, @Valid @RequestBody ReportRequestDto request,
                                                         Authentication authentication, HttpServletRequest httpRequest) {
        return report(ReportTarget.board(boardId), request, authentication, httpRequest);
    }

    @Operation(summary = "댓글이나 답글 신고 (자기 댓글은 신고할 수 없다)")
    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping("/comments/{commentId}/reports")
    public ResponseEntity<ApiResponse<Void>> reportComment(@PathVariable Long commentId, @Valid @RequestBody ReportRequestDto request,
                                                           Authentication authentication, HttpServletRequest httpRequest) {
        return report(ReportTarget.comment(commentId), request, authentication, httpRequest);
    }

    private ResponseEntity<ApiResponse<Void>> report(ReportTarget target, ReportRequestDto request,
                                                     Authentication authentication, HttpServletRequest httpRequest) {
        String memberId = LoginState.memberIdOrNull(authentication, httpRequest);
        if (memberId != null) {
            reportService.reportAsMember(target, request, memberId);
        } else {
            reportService.reportAsGuest(target, request, httpRequest.getRemoteAddr());
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(null, "신고를 접수했습니다."));
    }
}
