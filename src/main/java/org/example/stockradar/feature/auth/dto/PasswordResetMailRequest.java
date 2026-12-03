package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** 비밀번호 재설정 메일 요청 (POST /api/v1/auth/password-reset-mails) */
public record PasswordResetMailRequest(
        @NotBlank(message = "이메일을 입력하세요.") @Email(message = "이메일 형식이 아닙니다.") String email) {
}
