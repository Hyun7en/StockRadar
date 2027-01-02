package org.example.stockradar.feature.inquiry.entity;

import jakarta.persistence.EnumeratedValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 문의의 상태. 답변을 기다림, 답변함. DB와 API에는 숫자(code)로 나간다 (#405) */
@Getter
@RequiredArgsConstructor
public enum InquiryStatus {
    WAITING(0), ANSWERED(1);

    @EnumeratedValue
    private final int code;
}
