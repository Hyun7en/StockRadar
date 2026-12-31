package org.example.stockradar.feature.inquiry.dto;

/** 문의 관리의 탭에 적는 수 (#336): 답변할 문의, 메일을 못 보낸 답변 */
public record InquiryCountsDto(long waiting, long mailFailed) {
}
