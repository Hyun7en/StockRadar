package org.example.stockradar.feature.inquiry.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 내 문의 고치기 (PUT /api/v1/members/me/inquiries/{id}, #342). 분류는 바꾸지 않는다 */
public record MyInquiryEditDto(
        @NotBlank(message = "제목을 입력하세요.")
        @Size(max = 255, message = "제목은 255자까지 쓸 수 있습니다.")
        String title,
        @NotBlank(message = "문의 내용을 입력하세요.")
        @Size(max = 255, message = "문의 내용은 255자까지 쓸 수 있습니다.")
        String content) {
}
