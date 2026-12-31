package org.example.stockradar.feature.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.example.stockradar.feature.auth.entity.Member;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 내 정보 (GET/PATCH /api/v1/members/me). 본인에게만 내려간다. hasPassword: 소셜 로그인으로만 가입했으면 false.
 * nicknameChangeableAt: 닉네임을 다시 바꿀 수 있는 때, 지금 바꿀 수 있으면 null (#362).
 * confirmWrites: 내 글과 댓글을 고칠 때도 비밀번호를 확인할지 (#364).
 * canLeaveDiscordServer: 탈퇴할 때 StockRadar 디스코드 서버에서도 나갈 수 있는지 (#368)
 */
public record ProfileResponse(String memberId, String nickname, @Schema(nullable = true) String memberPhone,
                              List<String> linkedProviders, boolean hasPassword,
                              @Schema(nullable = true) LocalDateTime nicknameChangeableAt, boolean confirmWrites,
                              boolean canLeaveDiscordServer) {

    public static ProfileResponse from(Member member, boolean canLeaveDiscordServer) {
        return new ProfileResponse(member.getMemberId(), member.getNickname(), member.getMemberPhone(),
                member.linkedProviders(), member.hasPassword(), member.nicknameChangeableAt(LocalDateTime.now()),
                member.isConfirmWrites(), canLeaveDiscordServer);
    }
}
