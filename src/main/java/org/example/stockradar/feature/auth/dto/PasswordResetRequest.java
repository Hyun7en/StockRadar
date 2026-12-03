package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 비밀번호 재설정 (POST /api/v1/auth/password-reset). token은 재설정 메일 링크에 담긴 값 */
public record PasswordResetRequest(
        @NotBlank String token,
        @NotBlank(message = "새 비밀번호를 입력하세요.") @Size(max = 100, message = "비밀번호가 너무 깁니다.") String newPassword) {

    @Override
    public String toString() {
        return "PasswordResetRequest[token=***, newPassword=***]";
    }
}
