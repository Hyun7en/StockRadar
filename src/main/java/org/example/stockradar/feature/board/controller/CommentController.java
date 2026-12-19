package org.example.stockradar.feature.board.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.example.stockradar.config.OpenApiConfig;
import org.springframework.web.bind.annotation.ResponseStatus;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.board.dto.CommentDeleteRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.dto.CommentResponseDto;
import org.example.stockradar.feature.board.service.CommentService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.example.stockradar.global.response.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;


/**
 * @author Hyun7en
 */

//RestController 사용해서 해보기
@Slf4j
@Tag(name = "댓글", description = "조회는 공개, 작성·삭제는 로그인 필요")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CommentController {

    private final CommentService commentService;

    // 댓글 삽입 (Insert)
    @Operation(summary = "댓글 작성")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @ResponseStatus(HttpStatus.CREATED) // 문서에 201로 보이게 (실제 상태는 ResponseEntity가 정함)
    @PostMapping("/boards/{boardId}/comments")
    public ResponseEntity<ApiResponse<CommentRequestDto>> insertComment(@PathVariable Long boardId, @Valid @RequestBody CommentRequestDto commentDto, Authentication authentication) {
        commentDto.setBoardId(boardId);
        log.info("Insert comment request: boardId={}", boardId);
        String memberId = requireLogin(authentication);
        CommentRequestDto savedComment = commentService.insertComment(commentDto, memberId);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(savedComment));
    }

    // 댓글 목록 조회 (페이징 처리 포함)
    @Operation(summary = "댓글 목록")
    @GetMapping("/boards/{boardId}/comments")
    public ResponseEntity<ApiResponse<PageResponse<CommentResponseDto>>> getComments(@PathVariable Long boardId, @RequestParam(defaultValue = "0") int page,
                                                                            Authentication authentication) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), 10, Sort.by("createdAt").descending());
        String viewerId = authentication == null ? null : authentication.getName();
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.of(commentService.getComments(boardId, pageable, viewerId))));
    }

    /** 본문에는 확인용 비밀번호만 담는다: {"password": "..."}. 비밀번호가 없는 소셜 회원은 null */
    @Operation(summary = "댓글 삭제 (작성자, 비밀번호 확인)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @DeleteMapping("/comments/{commentId}")
    public ResponseEntity<ApiResponse<Void>> softDeleteComment(@PathVariable Long commentId, @RequestBody CommentDeleteRequestDto request, Authentication authentication) {
        request.setCommentId(commentId);
        String memberId = requireLogin(authentication);
        log.info("Delete comment request: commentId={}", request.getCommentId());
        if (!commentService.softDeleteComment(request, memberId)) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH);
        }
        return ResponseEntity.ok(ApiResponse.ok(null, "댓글 삭제에 성공했습니다."));
    }

    private String requireLogin(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "로그인 해주세요.");
        }
        return authentication.getName();
    }
}
