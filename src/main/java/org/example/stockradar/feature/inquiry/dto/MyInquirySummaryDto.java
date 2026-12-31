package org.example.stockradar.feature.inquiry.dto;

import java.util.List;

/** 새 답변의 수와, 내가 문의한 적이 있는 분류 (#342). 헤더와 메뉴의 표시, 내 문의의 분류 단추에 쓴다 */
public record MyInquirySummaryDto(long newAnswers, List<InquiryCategoryDto> categories) {

    public record InquiryCategoryDto(Integer category, Long newAnswers) {
    }
}
