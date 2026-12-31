package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** 소셜 가입 요청 (POST /api/v1/auth/social-signup). 소셜 계정 정보는 받지 않는다. 서버가 쿠키로 찾는다 */
public record SocialSignupRequest(
        @NotBlank @Pattern(regexp = NicknamePolicy.PATTERN, message = NicknamePolicy.MESSAGE) String nickname,
        @NotNull(message = MemberSignupDto.AGREE_MESSAGE) @AssertTrue(message = MemberSignupDto.AGREE_MESSAGE) Boolean agreed) {
}
