package org.example.stockradar.feature.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import org.example.stockradar.feature.auth.entity.Member;

@Builder
public record ViewResponseDto(
        /** 비로그인(GUEST)이면 null */
        @Schema(nullable = true)
        String memberId,
        /** 비로그인(GUEST)이면 null */
        @Schema(nullable = true)
        String nickname,
        @Schema(allowableValues = {"GUEST", "MEMBER", "ADMIN"})
        String role) {

    public static ViewResponseDto from(Member member) {
        return new ViewResponseDto(member.getMemberId(), member.getNickname(), member.getRole().name());
    }
}
