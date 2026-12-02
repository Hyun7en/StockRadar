package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 로그인 요청 (POST /api/v1/auth/login) */
public record LoginRequest(@NotBlank String memberId, @NotBlank String memberPw) {
}
