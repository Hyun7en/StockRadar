package org.example.stockradar.feature.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 회원 탈퇴 확인 (DELETE /api/v1/members/me). 비밀번호가 없는 회원(소셜 전용)은 null */
public record WithdrawRequest(@Schema(nullable = true) String password) {
}
