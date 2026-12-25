package org.example.stockradar.feature.board.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 새로 쓴 댓글 (#259). 화면이 그 댓글이 있는 쪽으로 간다 */
public record CommentCreatedDto(long commentId,
                                @Schema(description = "새 댓글이 있는 목록의 쪽 (0부터). 답글이면 그 댓글이 있는 쪽") int page) {
}
