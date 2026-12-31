package org.example.stockradar.feature.board.dto;

import org.example.stockradar.feature.board.entity.ReportResult;

import java.time.LocalDateTime;

/** 처리한 신고의 한 줄 (#352). 여러 번 처리했으면 결과와 때는 마지막 것이다 */
public record HandledReportDto(
        /* 처리한 신고만 묶은 것. 처리한 뒤 새로 들어온 신고는 넣지 않는다 */
        ReportedPostDto post,
        ReportResult result,
        LocalDateTime handledAt,
        /* 신고된 글이나 댓글이 지워졌으면 true. 누가 지웠는지는 모른다 */
        boolean deleted,
        /* 글이나, 댓글이 달린 글이 지워졌으면 true. 원래 글을 볼 수 없다 */
        boolean boardDeleted) {
}
