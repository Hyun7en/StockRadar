package org.example.stockradar.feature.customerInquiryprocessing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 관리자 답변 (POST /api/v1/admin/inquiries/{id}/answer). 답변은 문의자 이메일로도 보낸다 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomerInquiryProcessingRequestDto {
    @NotBlank(message = "답변 제목을 입력하세요.")
    @Size(max = 255, message = "답변 제목은 255자까지 쓸 수 있습니다.")
    private String processingTitle;

    @NotBlank(message = "답변 내용을 입력하세요.")
    @Size(max = 255, message = "답변 내용은 255자까지 쓸 수 있습니다.")
    private String processingContent;
}
