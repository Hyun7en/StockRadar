package org.example.stockradar.feature.board.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.example.stockradar.feature.board.entity.ReportReason;
import org.example.stockradar.feature.board.entity.ReportTarget;

import java.time.LocalDateTime;
import java.util.List;

/** 관리자가 보는 신고 목록의 한 줄 (#265). 같은 글이나 댓글의 신고를 묶는다. 신고한 사람의 이메일은 넣지 않는다 */
public record ReportedPostDto(
        ReportTarget.Type type,
        /* 댓글이면 그 댓글을 단 글 */
        Long boardId,
        @Schema(nullable = true) Long commentId,
        String boardTitle,
        /* 신고된 글의 본문이나 댓글 */
        String content,
        /* 글에 붙은 사진 수. 댓글은 0 (#277) */
        long imageCount,
        String nickname,
        boolean guest,
        /* 처음 신고된 뒤에 글이나 댓글을 고쳤으면 true */
        boolean editedAfterReport,
        /* 신고 없이 지운 것은 지운 때 (#353) */
        LocalDateTime lastReportedAt,
        long reportCount,
        /* 많은 이유부터 */
        List<ReasonCount> reasons,
        /* 신고한 사람이 남긴 내용. 최근 신고부터 */
        List<Detail> details,
        /* 처리하면 결과를 메일로 받을 사람 수 */
        long recipientCount) {

    public record ReasonCount(ReportReason reason, long count) {
    }

    public record Detail(ReportReason reason, String text, LocalDateTime createdAt) {
    }
}
