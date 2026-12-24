package org.example.stockradar.feature.board.dto;

import jakarta.validation.constraints.NotNull;
import org.example.stockradar.feature.board.entity.ReportResult;

/** 신고 처리 (#265). DELETED는 글이나 댓글을 지우고, KEPT는 그대로 둔다 */
public record ReportResolveRequestDto(@NotNull(message = "처리 방법을 골라 주세요.") ReportResult result) {
}
