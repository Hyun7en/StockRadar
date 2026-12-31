package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** 비밀번호가 없는 소셜 회원의 비밀번호 만들기 (POST /api/v1/members/me/password, #364). code는 내 이메일로 받은 인증번호 */
public record PasswordCreateRequest(
        @NotBlank(message = "인증번호를 입력하세요.") String code,
        @NotBlank @Pattern(regexp = PasswordPolicy.PATTERN, message = PasswordPolicy.MESSAGE) String newPassword) {

    /** 비밀번호가 로그에 남지 않게 */
    @Override
    public String toString() {
        return "PasswordCreateRequest[]";
    }
}
