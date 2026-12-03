package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 내 정보 수정 (PATCH /api/v1/members/me).
 * memberPhone을 지금과 다른 번호로 바꾸려면 먼저 그 번호로 SMS 인증을 마쳐야 한다. 비우면 번호를 지운다.
 */
public record ProfileUpdateRequest(
        @NotBlank(message = "이름을 입력하세요.") @Size(max = 50, message = "이름은 50자까지 쓸 수 있습니다.") String userName,
        @Size(max = 20, message = "휴대폰 번호가 너무 깁니다.") String memberPhone) {
}
