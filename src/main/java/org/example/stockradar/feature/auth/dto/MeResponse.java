package org.example.stockradar.feature.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import org.example.stockradar.feature.auth.entity.Member;

@Builder
public record MeResponse(
        /** 비로그인(GUEST)이면 null */
        @Schema(nullable = true)
        String memberId,
        /** 비로그인(GUEST)이면 null */
        @Schema(nullable = true)
        String nickname,
        @Schema(allowableValues = {"GUEST", "MEMBER", "ADMIN"})
        String role) {

    public static MeResponse from(Member member) {
        return new MeResponse(member.getMemberId(), member.getNickname(), member.getRole().name());
    }
}
