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
    @Schema(nullable = true, description = "문의한 사람이 문의를 고친 때. 고친 적이 없으면 null. 답변할 때 그대로 돌려보낸다")
    private LocalDateTime updatedAt;
    private String memberEmail; // 문의 작성자 이름
    @Schema(nullable = true, description = "보낸 답변. 답변하지 않았으면 null. 미처리 문의 목록에는 없다")
    private InquiryAnswerDto answer;
}
