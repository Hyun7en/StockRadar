package org.example.stockradar.feature.board.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.example.stockradar.feature.board.entity.ReportResult;

import java.time.LocalDateTime;

/** 처리한 신고나, 관리자가 신고 없이 지운 글과 댓글의 한 줄 (#352, #353) */
public record HandledReportDto(
        /* 처리한 신고만 묶은 것. 처리한 뒤 새로 들어온 신고는 넣지 않는다 */
        ReportedPostDto post,
        /* 마지막으로 처리한 결과. 신고 없이 지웠으면 null */
        @Schema(nullable = true) ReportResult result,
        /* 마지막으로 처리한 때와 관리자가 지운 때 중 늦은 것 */
        LocalDateTime handledAt,
        /* 글이나 댓글이 지금 지워져 있으면 true */
        boolean deleted,
        /* 관리자가 지웠으면 true. 이것만 되살릴 수 있다. V24 전에 지운 것은 false */
        boolean deletedByAdmin,
        /* 글이나, 댓글이 달린 글이 지워졌으면 true. 원래 글을 볼 수 없다 */
        boolean boardDeleted) {
}
