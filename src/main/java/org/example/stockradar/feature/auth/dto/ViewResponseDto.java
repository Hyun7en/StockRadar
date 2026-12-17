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
}
