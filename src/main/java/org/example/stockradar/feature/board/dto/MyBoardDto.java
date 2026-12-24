package org.example.stockradar.feature.board.dto;

import org.example.stockradar.feature.board.entity.BoardCategory;

import java.time.LocalDateTime;

/** 내가 쓴 글 목록의 한 줄 (#263) */
public record MyBoardDto(Long boardId, String boardTitle, BoardCategory category, LocalDateTime createdAt, long likeCount, long commentCount) {
}
