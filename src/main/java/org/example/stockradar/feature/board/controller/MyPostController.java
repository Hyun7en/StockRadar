package org.example.stockradar.feature.board.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.config.OpenApiConfig;
import org.example.stockradar.feature.board.dto.MyBoardDto;
import org.example.stockradar.feature.board.dto.MyCommentDto;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.feature.board.service.CommentService;
import org.example.stockradar.global.response.ApiResponse;
import org.example.stockradar.global.response.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 내가 쓴 글과 댓글 (#263). 로그인한 본인 것만 준다. 비로그인은 SecurityConfig가 401로 막는다 */
@Tag(name = "게시판")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/members/me")
@RequiredArgsConstructor
public class MyPostController {

    private static final int PAGE_SIZE = 10;

    private final BoardService boardService;
    private final CommentService commentService;

    @Operation(summary = "내가 쓴 글 목록 (최신순)")
    @GetMapping("/boards")
    public ResponseEntity<ApiResponse<PageResponse<MyBoardDto>>> getMyBoards(@RequestParam(defaultValue = "0") int page,
                                                                             Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.of(boardService.findMyBoards(authentication.getName(), pageable(page)))));
    }

    @Operation(summary = "내가 쓴 댓글과 답글 목록 (최신순)", description = "원래 글이 지워졌으면 나오지 않는다")
    @GetMapping("/comments")
    public ResponseEntity<ApiResponse<PageResponse<MyCommentDto>>> getMyComments(@RequestParam(defaultValue = "0") int page,
                                                                                 Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.of(commentService.findMyComments(authentication.getName(), pageable(page)))));
    }

    private static Pageable pageable(int page) {
        return PageRequest.of(Math.max(page, 0), PAGE_SIZE);
    }
}
