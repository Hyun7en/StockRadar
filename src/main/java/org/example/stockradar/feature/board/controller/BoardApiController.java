package org.example.stockradar.feature.board.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.example.stockradar.config.OpenApiConfig;
import org.springframework.web.bind.annotation.ResponseStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.board.dto.BoardDeleteRequestDto;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.BoardCategory;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.example.stockradar.global.response.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 게시글 JSON API (ADR 0008). 조회는 공개, 작성·수정·삭제는 회원 또는 비회원 닉네임·비밀번호 (#215) */
@Tag(name = "게시판", description = "조회는 공개, 작성·수정·삭제는 회원 또는 비회원 닉네임·비밀번호")
@RestController
@RequestMapping("/api/v1/boards")
@RequiredArgsConstructor
public class BoardApiController {

    private static final int PAGE_SIZE = 10;

    private final BoardService boardService;

    /** 최신순 목록. 말머리, 모델, 제목 검색은 함께 쓸 수 있다 (#255) */
    @Operation(summary = "게시글 목록 (최신순)", description = "category(말머리), model(모델 slug), keyword(제목 검색)는 선택이고 함께 쓸 수 있다")
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<BoardResponseDto>>> getBoards(@RequestParam(required = false) BoardCategory category,
                                                                         @RequestParam(required = false) String model,
                                                                         @RequestParam(required = false) String keyword,
                                                                         @RequestParam(defaultValue = "0") int page) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), PAGE_SIZE);
        Page<BoardResponseDto> boards = boardService.findBoards(category, StringUtils.hasText(model) ? model : null,
                StringUtils.hasText(keyword) ? keyword.strip() : null, pageable);
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.of(boards)));
    }

    /** 상세 조회. 조회수가 1 오른다 */
    @Operation(summary = "게시글 상세 (조회수 1 증가)")
    @GetMapping("/{boardId}")
    public ResponseEntity<ApiResponse<BoardResponseDto>> getBoard(@PathVariable Long boardId, Authentication authentication) {
        String viewerId = authentication == null ? null : authentication.getName();
        return ResponseEntity.ok(ApiResponse.ok(boardService.findBoardResponseDtoByBoardId(boardId).markMine(viewerId)));
    }

    /** 로그인했으면 회원 글, 아니면 guestNickname·guestPassword로 비회원 글 (#215) */
    @Operation(summary = "게시글 작성 (로그인하지 않았으면 비회원 닉네임·비밀번호)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @ResponseStatus(HttpStatus.CREATED) // 문서에 201로 보이게 (실제 상태는 ResponseEntity가 정함)
    @PostMapping
    public ResponseEntity<ApiResponse<Map<String, Long>>> createBoard(@Valid @RequestBody BoardRequestDto request,
                                                                      Authentication authentication,
                                                                      HttpServletRequest httpRequest) {
        String memberId = LoginState.memberIdOrNull(authentication, httpRequest);
        Board board;
        if (memberId != null) {
            board = boardService.saveBoard(request, memberId);
        } else if (request.hasGuestInfo()) {
            board = boardService.saveGuestBoard(request, httpRequest.getRemoteAddr());
        } else {
            throw LoginState.loginOrGuestRequired();
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(Map.of("boardId", board.getBoardId())));
    }

    /** 회원 글은 작성자만, 비회원 글은 글 비밀번호(guestPassword)로 고친다. 수정된 게시글을 돌려준다 */
    @Operation(summary = "게시글 수정 (회원 글은 작성자, 비회원 글은 글 비밀번호)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @PutMapping("/{boardId}")
    public ResponseEntity<ApiResponse<BoardResponseDto>> updateBoard(@PathVariable Long boardId,
                                                                     @Valid @RequestBody BoardRequestDto request,
                                                                     Authentication authentication,
                                                                     HttpServletRequest httpRequest) {
        String memberId = LoginState.memberIdOrNull(authentication, httpRequest);
        boardService.updateBoard(boardId, request, memberId);
        return ResponseEntity.ok(ApiResponse.ok(boardService.findBoard(boardId).markMine(memberId)));
    }

    /** 본문에는 확인용 비밀번호만 담는다: {"password": "..."}. 회원 글은 계정 비밀번호(없는 소셜 회원은 null), 비회원 글은 글 비밀번호 */
    @Operation(summary = "게시글 삭제 (회원 글은 작성자 계정 비밀번호, 비회원 글은 글 비밀번호)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @DeleteMapping("/{boardId}")
    public ResponseEntity<ApiResponse<Void>> deleteBoard(@PathVariable Long boardId,
                                                         @RequestBody BoardDeleteRequestDto request,
                                                         Authentication authentication,
                                                         HttpServletRequest httpRequest) {
        String memberId = LoginState.memberIdOrNull(authentication, httpRequest);
        if (!boardService.deleteBoard(boardId, request.getPassword(), memberId)) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH, "비밀번호가 올바르지 않습니다.");
        }
        return ResponseEntity.ok(ApiResponse.ok(null, "게시글이 삭제되었습니다."));
    }
}
