package org.example.stockradar.feature.board.controller;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.board.dto.BoardDeleteRequestDto;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 게시글 JSON API. 목록·상세·작성·수정은 아직 화면(BoardController) 폼이고 Step 7에서 옮긴다 (ADR 0008) */
@RestController
@RequestMapping("/api/v1/boards")
@RequiredArgsConstructor
public class BoardApiController {

    private final BoardService boardService;

    /** 본문에는 확인용 비밀번호만 담는다: {"password": "..."} */
    @DeleteMapping("/{boardId}")
    public ResponseEntity<ApiResponse<Map<String, String>>> deleteBoard(@PathVariable Long boardId,
                                                                        @RequestBody BoardDeleteRequestDto request,
                                                                        Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "로그인 해주세요.");
        }

        boolean isDeleted = boardService.deleteBoard(boardId, request.getPassword(), authentication.getName());
        if (!isDeleted) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH, "비밀번호가 올바르지 않습니다.");
        }

        return ResponseEntity.ok(ApiResponse.ok(Map.of("redirectUrl", "/board/list"), "게시글이 삭제되었습니다."));
    }
}
