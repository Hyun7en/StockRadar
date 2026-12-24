package org.example.stockradar.feature.board.dto;

import java.time.LocalDateTime;

/** 내가 쓴 댓글 목록의 한 줄 (#263). 답글도 들어 있다. boardId와 boardTitle은 댓글을 단 글이다 */
public record MyCommentDto(Long commentId, String content, Long boardId, String boardTitle, LocalDateTime createdAt) {
}
