package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 인증번호 확인 (POST /api/v1/auth/sms-codes/verify) */
public record SmsVerifyRequest(@NotBlank String phone, @NotBlank String code) {
}
