package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 인증번호 발송 (POST /api/v1/auth/sms-codes) */
public record SmsCodeRequest(@NotBlank String phone) {
}
