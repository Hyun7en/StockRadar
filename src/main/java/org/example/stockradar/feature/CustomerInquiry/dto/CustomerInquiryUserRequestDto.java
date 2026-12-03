package org.example.stockradar.feature.CustomerInquiry.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 고객문의 접수 (POST /api/v1/inquiries). 작성자는 로그인 정보로 정한다 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CustomerInquiryUserRequestDto {
    @NotBlank(message = "제목을 입력하세요.")
    @Size(max = 255, message = "제목은 255자까지 쓸 수 있습니다.")
    private String title;       // 문의 제목

    /** 1 일반 문의, 2 기술 지원, 3 결제 관련, 4 피드백, 5 기타 */
    @NotNull(message = "카테고리를 선택하세요.")
    @Min(value = 1, message = "카테고리를 선택하세요.")
    @Max(value = 5, message = "카테고리를 선택하세요.")
    private Integer category;

    @NotBlank(message = "문의 내용을 입력하세요.")
    @Size(max = 255, message = "문의 내용은 255자까지 쓸 수 있습니다.")
    private String content;     // 문의 내용
}
