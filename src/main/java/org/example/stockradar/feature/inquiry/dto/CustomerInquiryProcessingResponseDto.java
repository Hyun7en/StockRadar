package org.example.stockradar.feature.inquiry.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomerInquiryProcessingResponseDto {
    private Long inquiryId;
    private String inquiryTitle;
    private Integer inquiryCategory;
    @Schema(nullable = true)
    private String inquiryContent;
    private Integer inquiryStatus;
    private LocalDateTime createdAt;
    private String memberEmail; // 문의 작성자 이름
    @Schema(nullable = true, description = "보낸 답변. 답변하지 않았으면 null. 미처리 문의 목록에는 없다")
    private InquiryAnswerDto answer;
}
