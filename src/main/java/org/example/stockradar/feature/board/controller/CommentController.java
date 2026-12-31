package org.example.stockradar.feature.board.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.example.stockradar.config.OpenApiConfig;
import org.springframework.web.bind.annotation.ResponseStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.board.dto.CommentCreatedDto;
import org.example.stockradar.feature.board.dto.CommentDeleteRequestDto;
import org.example.stockradar.feature.board.dto.CommentEditRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.dto.CommentResponseDto;
import org.example.stockradar.feature.board.service.CommentService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.example.stockradar.global.response.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;


/**
 * @author Hyun7en
 */

//RestController 사용해서 해보기
@Slf4j
@Tag(name = "댓글", description = "조회는 공개, 작성·수정·삭제는 회원 또는 비회원 닉네임·비밀번호")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CommentController {

    private static final int PAGE_SIZE = 10;

    private final CommentService commentService;

    // 댓글 삽입 (Insert). 로그인했으면 회원 댓글, 아니면 guestNickname·guestPassword로 비회원 댓글 (#215)
    @Operation(summary = "댓글과 답글 작성 (로그인하지 않았으면 비회원 닉네임·비밀번호)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @ResponseStatus(HttpStatus.CREATED) // 문서에 201로 보이게 (실제 상태는 ResponseEntity가 정함)
    @PostMapping("/boards/{boardId}/comments")
    public ResponseEntity<ApiResponse<CommentCreatedDto>> insertComment(@PathVariable Long boardId, @Valid @RequestBody CommentRequestDto commentDto,
                                                                        Authentication authentication, HttpServletRequest httpRequest) {
        commentDto.setBoardId(boardId);
        log.info("Insert comment request: boardId={}", boardId);
        String memberId = LoginState.memberIdOrNull(authentication, httpRequest);
        Long commentId;
        if (memberId != null) {
            commentId = commentService.insertComment(commentDto, memberId);
        } else if (commentDto.hasGuestInfo()) {
            commentId = commentService.insertGuestComment(commentDto, httpRequest.getRemoteAddr());
        } else {
            throw LoginState.loginOrGuestRequired();
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
                new CommentCreatedDto(commentId, commentService.findPage(commentDto.getParentId() != null ? commentDto.getParentId() : commentId, PAGE_SIZE))));
    }

    /** 답글은 쪽 수에 넣지 않고, 그 댓글과 함께 모두 준다 (#259) */
    @Operation(summary = "댓글 목록 (오래된 순)", description = "댓글 10개씩, 답글은 replies에 모두. 지운 댓글은 답글이 남아 있을 때만 deleted=true로 자리를 남긴다")
    @GetMapping("/boards/{boardId}/comments")
    public ResponseEntity<ApiResponse<PageResponse<CommentResponseDto>>> getComments(@PathVariable Long boardId, @RequestParam(defaultValue = "0") int page,
                                                                            Authentication authentication) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), PAGE_SIZE);
        String viewerId = authentication == null ? null : authentication.getName();
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.of(commentService.getComments(boardId, pageable, viewerId))));
    }

    @Operation(summary = "댓글과 답글 수정 (회원 댓글은 작성자, 비회원 댓글은 댓글 비밀번호)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @PutMapping("/comments/{commentId}")
    public ResponseEntity<ApiResponse<Void>> editComment(@PathVariable Long commentId, @Valid @RequestBody CommentEditRequestDto request,
                                                         Authentication authentication, HttpServletRequest httpRequest) {
        commentService.editComment(commentId, request, LoginState.memberIdOrNull(authentication, httpRequest));
        return ResponseEntity.ok(ApiResponse.ok(null, "댓글을 고쳤습니다."));
    }

    /** 본문에는 확인용 비밀번호만 담는다: {"password": "..."}. 회원 댓글은 계정 비밀번호(없는 소셜 회원은 null), 비회원 댓글은 댓글 비밀번호 */
    @Operation(summary = "댓글 삭제 (회원 댓글은 작성자 계정 비밀번호, 비회원 댓글은 댓글 비밀번호)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @DeleteMapping("/comments/{commentId}")
    public ResponseEntity<ApiResponse<Void>> softDeleteComment(@PathVariable Long commentId, @RequestBody CommentDeleteRequestDto request,
                                                               Authentication authentication, HttpServletRequest httpRequest) {
        request.setCommentId(commentId);
        String memberId = LoginState.memberIdOrNull(authentication, httpRequest);
        log.info("Delete comment request: commentId={}", request.getCommentId());
        if (!commentService.softDeleteComment(request, memberId)) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH);
        }
        return ResponseEntity.ok(ApiResponse.ok(null, "댓글 삭제에 성공했습니다."));
    }

    /** 고치거나 지우기 전에 비밀번호를 먼저 묻는 화면용 (#261). 본문과 규칙은 삭제와 같고, 틀린 횟수도 함께 센다 */
    @Operation(summary = "댓글 비밀번호 확인 (회원 댓글은 작성자 계정 비밀번호, 비회원 댓글은 댓글 비밀번호)",
            description = "맞는지만 본다. 수정과 삭제는 비밀번호를 다시 확인한다")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @PostMapping("/comments/{commentId}/password-check")
    public ResponseEntity<ApiResponse<Void>> checkPassword(@PathVariable Long commentId, @RequestBody CommentDeleteRequestDto request,
                                                           Authentication authentication, HttpServletRequest httpRequest) {
        if (!commentService.checkPassword(commentId, request.getPassword(), LoginState.memberIdOrNull(authentication, httpRequest))) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH, "비밀번호가 올바르지 않습니다.");
        }
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
