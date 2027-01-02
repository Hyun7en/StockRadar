package org.example.stockradar.feature.inquiry.dto;

import lombok.Builder;

@Builder
public record CustomerInquiryResponseDto(
        Long inquiryId) {
}
