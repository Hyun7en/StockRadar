package org.example.stockradar.feature.inquiry.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.example.stockradar.feature.inquiry.entity.InquiryMailStatus;

import java.time.LocalDateTime;

/** 문의에 보낸 답변. 관리자가 본다 (#336) */
public record InquiryAnswerDto(
        String content,
        LocalDateTime answeredAt,
        @Schema(nullable = true, description = "답변을 고친 때. 고친 적이 없으면 null") LocalDateTime updatedAt,
        @Schema(nullable = true, description = "답변 메일의 상태. 상태를 남기기 전에 보낸 답변이면 null") InquiryMailStatus mailStatus) {
}
