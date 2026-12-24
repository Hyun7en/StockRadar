package org.example.stockradar.feature.board.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.stockradar.feature.auth.dto.EmailAddress;
import org.example.stockradar.feature.board.entity.ReportReason;

/** 신고 (#265). 빈 글자로 온 내용과 이메일은 없는 것으로 본다 */
public record ReportRequestDto(
        @NotNull(message = "신고 이유를 골라 주세요.") ReportReason reason,
        @Schema(nullable = true) @Size(max = DETAIL_MAX_LENGTH, message = "자세한 내용은 500자까지 쓸 수 있습니다.") String detail,
        /* 결과를 알리는 데만 쓰고 처리하면 지운다 */
        @Schema(nullable = true) @Email(message = "이메일 형식이 아닙니다.")
        @Pattern(regexp = EmailAddress.ASCII, message = EmailAddress.ASCII_MESSAGE)
        @Size(max = 100, message = "이메일은 100자까지 쓸 수 있습니다.") String email) {

    public static final int DETAIL_MAX_LENGTH = 500;

    /** 이메일과 신고 내용이 로그에 남지 않게 한다 */
    @Override
    public String toString() {
        return "ReportRequestDto[reason=" + reason + "]";
    }
}
