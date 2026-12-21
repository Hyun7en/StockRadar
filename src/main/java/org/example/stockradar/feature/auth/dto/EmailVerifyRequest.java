package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** 가입용 이메일 인증번호 확인 (POST /api/v1/auth/email-codes/verify) */
public record EmailVerifyRequest(@NotBlank @Email String email, @NotBlank String code) {

    public EmailVerifyRequest {
        email = EmailAddress.normalize(email);
    }
}
