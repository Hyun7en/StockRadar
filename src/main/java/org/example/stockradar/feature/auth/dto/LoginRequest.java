package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 로그인 요청 (POST /api/v1/auth/login). rememberMe는 "로그인 상태 유지"이고 안 보내면 false */
public record LoginRequest(@NotBlank String memberId, @NotBlank String memberPw, Boolean rememberMe) {

    // boolean으로 받으면 값이 없을 때 400이 된다 (Jackson 3)
    public LoginRequest {
        rememberMe = Boolean.TRUE.equals(rememberMe);
    }
}
