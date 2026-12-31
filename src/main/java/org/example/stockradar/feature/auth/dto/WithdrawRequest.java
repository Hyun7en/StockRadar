package org.example.stockradar.feature.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 회원 탈퇴 확인 (DELETE /api/v1/members/me). 비밀번호가 없는 회원(소셜 전용)은 null. leaveDiscordServer: 디스코드 서버에서도 나갈지, 없으면 나가지 않는다 (#368) */
public record WithdrawRequest(@Schema(nullable = true) String password, @Schema(nullable = true) Boolean leaveDiscordServer) {
}
