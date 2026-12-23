package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 가입용 이메일 인증번호 발송 (POST /api/v1/auth/email-codes) */
public record EmailCodeRequest(
        @NotBlank @Email @Pattern(regexp = EmailAddress.ASCII, message = EmailAddress.ASCII_MESSAGE)
        @Size(max = EmailAddress.MAX_LENGTH, message = EmailAddress.MAX_LENGTH_MESSAGE) String email) {

    public EmailCodeRequest {
        email = EmailAddress.normalize(email);
    }
}
