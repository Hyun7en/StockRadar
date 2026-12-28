package org.example.stockradar.feature.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 가입 화면에 보여 줄 소셜 계정 (GET /api/v1/auth/social-signup). provider: google, discord */
public record SocialSignupResponse(
        String provider,
        @Schema(nullable = true, description = "아이디로 쓸 이메일. 제공자가 확인한 이메일이 없으면 null") String email,
        String suggestedNickname) {
}
