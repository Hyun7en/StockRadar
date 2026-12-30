package org.example.stockradar.feature.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.example.stockradar.feature.auth.entity.Member;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ViewResponseDto {
    /** 비로그인(GUEST)이면 null */
    @Schema(nullable = true)
    private String memberId;
    /** 비로그인(GUEST)이면 null */
    @Schema(nullable = true)
    private String nickname;
    @Schema(allowableValues = {"GUEST", "MEMBER", "ADMIN"})
    private String role;

    public static ViewResponseDto from(Member member) {
        return new ViewResponseDto(member.getMemberId(), member.getNickname(), member.getRole().name());
    }
}
