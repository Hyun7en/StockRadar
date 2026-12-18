package org.example.stockradar.feature.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ViewResponseDto {
    /** 비로그인(GUEST)이면 null */
    @Schema(nullable = true)
    private String memberId;
    @Schema(allowableValues = {"GUEST", "MEMBER", "ADMIN"})
    private String role;
    /** GUEST인데 유효한 SESSION_ID가 있어 /auth/refresh로 다시 로그인 상태가 될 수 있으면 true (#105) */
    private boolean refreshable;
}
