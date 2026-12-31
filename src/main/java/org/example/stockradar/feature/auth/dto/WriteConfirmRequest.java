package org.example.stockradar.feature.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** 내 글과 댓글을 고칠 때도 비밀번호를 확인할지 (PUT /api/v1/members/me/write-confirm, #364). 끌 때는 계정 비밀번호가 필요하다 */
public record WriteConfirmRequest(
        @NotNull(message = "켤지 끌지 골라 주세요.") Boolean enabled,
        @Schema(nullable = true, description = "끌 때 확인할 계정 비밀번호. 켤 때는 보지 않는다") String password) {

    /** 비밀번호가 로그에 남지 않게 */
    @Override
    public String toString() {
        return "WriteConfirmRequest[enabled=" + enabled + "]";
    }
}
