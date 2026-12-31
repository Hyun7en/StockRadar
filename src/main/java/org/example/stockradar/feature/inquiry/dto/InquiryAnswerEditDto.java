package org.example.stockradar.feature.inquiry.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 보낸 답변 고치기 (PUT /api/v1/admin/inquiries/{id}/answer, #342) */
public record InquiryAnswerEditDto(
        @NotBlank(message = "답변 내용을 입력하세요.")
        @Size(max = 255, message = "답변 내용은 255자까지 쓸 수 있습니다.")
        String content) {
}
