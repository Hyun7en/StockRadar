package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** 가입용 이메일 인증번호 발송 (POST /api/v1/auth/email-codes) */
public record EmailCodeRequest(@NotBlank @Email String email) {
}
