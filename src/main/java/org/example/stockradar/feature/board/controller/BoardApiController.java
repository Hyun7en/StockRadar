package org.example.stockradar.feature.board.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.board.dto.BoardDeleteRequestDto;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 게시글 JSON API (ADR 0008). 조회는 공개, 작성·수정·삭제는 로그인 필요 */
@RestController
@RequestMapping("/api/v1/boards")
@RequiredArgsConstructor
public class BoardApiController {

    private static final int PAGE_SIZE = 10;

    private final BoardService boardService;

    /** 최신순 목록. keyword가 있으면 제목 검색 */
    @GetMapping
    public ResponseEntity<ApiResponse<Page<BoardResponseDto>>> getBoards(@RequestParam(required = false) String keyword,
                                                                         @RequestParam(defaultValue = "0") int page) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), PAGE_SIZE);
        Page<BoardResponseDto> boards = StringUtils.hasText(keyword)
                ? boardService.searchBoards(keyword.strip(), pageable)
                : boardService.findBoardListDto(pageable);
        return ResponseEntity.ok(ApiResponse.ok(boards));
    }

    /** 상세 조회. 조회수가 1 오른다 */
    @GetMapping("/{boardId}")
    public ResponseEntity<ApiResponse<BoardResponseDto>> getBoard(@PathVariable Long boardId, Authentication authentication) {
        String viewerId = authentication == null ? null : authentication.getName();
        return ResponseEntity.ok(ApiResponse.ok(boardService.findBoardResponseDtoByBoardId(boardId).markMine(viewerId)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Map<String, Long>>> createBoard(@Valid @RequestBody BoardRequestDto request,
                                                                      Authentication authentication) {
        String memberId = requireLogin(authentication);
        Long boardId = boardService.saveBoard(request, memberId).getBoardId();
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(Map.of("boardId", boardId)));
    }

    /** 작성자만 수정할 수 있다. 수정된 게시글을 돌려준다 */
    @PutMapping("/{boardId}")
    public ResponseEntity<ApiResponse<BoardResponseDto>> updateBoard(@PathVariable Long boardId,
                                                                     @Valid @RequestBody BoardRequestDto request,
                                                                     Authentication authentication) {
        String memberId = requireLogin(authentication);
        boardService.updateBoard(boardId, request, memberId);
        return ResponseEntity.ok(ApiResponse.ok(boardService.findBoard(boardId).markMine(memberId)));
    }

    /** 본문에는 확인용 비밀번호만 담는다: {"password": "..."} */
    @DeleteMapping("/{boardId}")
    public ResponseEntity<ApiResponse<Void>> deleteBoard(@PathVariable Long boardId,
                                                         @RequestBody BoardDeleteRequestDto request,
                                                         Authentication authentication) {
        String memberId = requireLogin(authentication);
        if (!boardService.deleteBoard(boardId, request.getPassword(), memberId)) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH, "비밀번호가 올바르지 않습니다.");
        }
        return ResponseEntity.ok(ApiResponse.ok(null, "게시글이 삭제되었습니다."));
    }

    private String requireLogin(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "로그인 해주세요.");
        }
        return authentication.getName();
    }
}
