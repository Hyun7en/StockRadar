package org.example.stockradar.feature.board.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.config.OpenApiConfig;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.feature.board.service.CommentService;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 관리자가 남의 글·댓글을 지운다 (#205). /api/v1/admin/** 은 SecurityConfig가 ADMIN만 들여보낸다 */
@Tag(name = "관리자 게시판", description = "글·댓글 삭제 (ADMIN 권한 필요)")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class BoardAdminController {

    private final BoardService boardService;
    private final CommentService commentService;

    @Operation(summary = "게시글 삭제 (관리자)")
    @DeleteMapping("/boards/{boardId}")
    public ResponseEntity<ApiResponse<Void>> deleteBoard(@PathVariable Long boardId) {
        boardService.deleteBoardByAdmin(boardId);
        return ResponseEntity.ok(ApiResponse.ok(null, "게시글을 삭제했습니다."));
    }

    @Operation(summary = "댓글 삭제 (관리자)")
    @DeleteMapping("/comments/{commentId}")
    public ResponseEntity<ApiResponse<Void>> deleteComment(@PathVariable Long commentId) {
        commentService.deleteCommentByAdmin(commentId);
        return ResponseEntity.ok(ApiResponse.ok(null, "댓글을 삭제했습니다."));
    }
}
