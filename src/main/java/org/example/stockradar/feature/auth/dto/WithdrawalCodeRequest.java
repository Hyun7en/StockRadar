package org.example.stockradar.feature.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 탈퇴 전의 본인 확인 (POST /api/v1/members/me/withdrawal/code/verify, #366). code는 내 이메일로 받은 인증번호 */
public record WithdrawalCodeRequest(@NotBlank(message = "인증번호를 입력하세요.") String code) {
}
