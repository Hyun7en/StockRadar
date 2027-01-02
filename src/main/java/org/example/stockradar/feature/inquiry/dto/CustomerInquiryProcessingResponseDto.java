package org.example.stockradar.feature.inquiry.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.time.LocalDateTime;

@Builder
public record CustomerInquiryProcessingResponseDto(
        Long inquiryId,
        String inquiryTitle,
        Integer inquiryCategory,
        @Schema(nullable = true)
        String inquiryContent,
        Integer inquiryStatus,
        LocalDateTime createdAt,
        @Schema(nullable = true, description = "문의한 사람이 문의를 고친 때. 고친 적이 없으면 null. 답변할 때 그대로 돌려보낸다")
        LocalDateTime updatedAt,
        String memberEmail, // 문의 작성자 이름
        @Schema(nullable = true, description = "보낸 답변. 답변하지 않았으면 null. 미처리 문의 목록에는 없다")
        InquiryAnswerDto answer) {
}
