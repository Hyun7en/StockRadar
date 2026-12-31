package org.example.stockradar.feature.inquiry.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 관리자 답변 (POST /api/v1/admin/inquiries/{id}/answer). 답변은 문의한 사람의 내 문의에 보이고, 메일로는 답변이 왔다고만 알린다 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomerInquiryProcessingRequestDto {
    @NotBlank(message = "답변 내용을 입력하세요.")
    @Size(max = 255, message = "답변 내용은 255자까지 쓸 수 있습니다.")
    private String processingContent;

    @Schema(nullable = true, description = "보고 답한 문의의 updatedAt. 그사이 문의가 바뀌었으면 409")
    private LocalDateTime inquiryUpdatedAt;
}
