package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 아이디 찾기 (POST /api/v1/auth/find-id). 먼저 이 번호로 SMS 인증을 마쳐야 한다 */
public record FindIdRequest(@NotBlank(message = "휴대폰 번호를 입력하세요.") String phone) {
}
