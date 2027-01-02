package org.example.stockradar.feature.board.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.config.OpenApiConfig;
import org.example.stockradar.feature.board.dto.GuestIpResponse;
import org.example.stockradar.feature.board.service.BoardAdminService;
import org.example.stockradar.feature.board.service.CommentService;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 관리자가 남의 글·댓글을 지우고(#205) 되살리고(#353) 비회원 작성 IP를 본다(#215). /api/v1/admin/** 은 SecurityConfig가 ADMIN만 들여보낸다 */
@Tag(name = "관리자 게시판", description = "글·댓글 삭제와 되살리기, 비회원 작성 IP (ADMIN 권한 필요)")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class BoardAdminController {

    private final BoardAdminService boardAdminService;
    private final CommentService commentService;

    @Operation(summary = "게시글 삭제 (관리자)")
    @DeleteMapping("/boards/{boardId}")
    public ResponseEntity<ApiResponse<Void>> deleteBoard(@PathVariable Long boardId) {
        boardAdminService.deleteBoardByAdmin(boardId);
        return ResponseEntity.ok(ApiResponse.ok(null, "게시글을 삭제했습니다."));
    }

    @Operation(summary = "댓글 삭제 (관리자)")
    @DeleteMapping("/comments/{commentId}")
    public ResponseEntity<ApiResponse<Void>> deleteComment(@PathVariable Long commentId) {
        commentService.deleteCommentByAdmin(commentId);
        return ResponseEntity.ok(ApiResponse.ok(null, "댓글을 삭제했습니다."));
    }

    @Operation(summary = "관리자가 지운 게시글 되살리기", description = "쓴 사람이 지웠거나 이미 되살렸으면 409, 없으면 404")
    @PostMapping("/boards/{boardId}/restore")
    public ResponseEntity<ApiResponse<Void>> restoreBoard(@PathVariable Long boardId) {
        boardAdminService.restoreBoardByAdmin(boardId);
        return ResponseEntity.ok(ApiResponse.ok(null, "게시글을 되살렸습니다."));
    }

    @Operation(summary = "관리자가 지운 댓글 되살리기", description = "쓴 사람이 지웠거나 이미 되살렸거나 댓글이 달린 글이 지워져 있으면 409, 없으면 404")
    @PostMapping("/comments/{commentId}/restore")
    public ResponseEntity<ApiResponse<Void>> restoreComment(@PathVariable Long commentId) {
        commentService.restoreCommentByAdmin(commentId);
        return ResponseEntity.ok(ApiResponse.ok(null, "댓글을 되살렸습니다."));
    }

    // IP는 응답으로만 주고 로그에 남기지 않는다 (ADR 0023). 누가 봤는지는 접속기록에 남는다 (ADR 0030)
    @Operation(summary = "비회원 글 작성 IP (관리자, 지운 글 포함, 3개월 보관)")
    @GetMapping("/boards/{boardId}/ip")
    public ResponseEntity<ApiResponse<GuestIpResponse>> boardIp(@PathVariable Long boardId) {
        return ResponseEntity.ok(ApiResponse.ok(new GuestIpResponse(boardAdminService.findGuestIp(boardId))));
    }

    @Operation(summary = "비회원 댓글 작성 IP (관리자, 지운 댓글 포함, 3개월 보관)")
    @GetMapping("/comments/{commentId}/ip")
    public ResponseEntity<ApiResponse<GuestIpResponse>> commentIp(@PathVariable Long commentId) {
        return ResponseEntity.ok(ApiResponse.ok(new GuestIpResponse(commentService.findGuestIp(commentId))));
    }
}
