package org.example.stockradar.feature.customerInquiryprocessing.dto;

/** 답변 등록 결과. 답변은 메일과 상관없이 저장되고, mailSent=false면 문의자에게 메일이 가지 않았다 (#110) */
public record InquiryAnswerResultDto(boolean mailSent) {
}
