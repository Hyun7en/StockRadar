package org.example.stockradar.feature.inquiry.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 내 문의 하나 (#342). 문의한 사람이 보므로 메일 상태 같은 관리자 정보는 넣지 않는다 */
public record MyInquiryDto(
        Long inquiryId,
        Integer category,
        String title,
        String content,
        LocalDateTime createdAt,
        @Schema(nullable = true, description = "받은 답변. 아직 답변이 없으면 null") MyAnswerDto answer,
        @Schema(description = "아직 열어 보지 않은 답변이 있다") boolean newAnswer) {

    /** 목록 쿼리가 부른다. 답변이 없으면 뒤의 네 값이 모두 null이다 */
    public MyInquiryDto(Long inquiryId, Integer category, String title, String content, LocalDateTime createdAt,
                        String answer, LocalDateTime answeredAt, LocalDateTime answerUpdatedAt, Boolean unread) {
        this(inquiryId, category, title, content, createdAt,
                answer == null ? null : new MyAnswerDto(answer, answeredAt, answerUpdatedAt), Boolean.TRUE.equals(unread));
    }

    public record MyAnswerDto(
            String content,
            LocalDateTime answeredAt,
            @Schema(nullable = true, description = "답변을 고친 때. 고친 적이 없으면 null") LocalDateTime updatedAt) {
    }
}
