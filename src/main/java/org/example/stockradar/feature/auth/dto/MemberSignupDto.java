package org.example.stockradar.feature.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.util.StringUtils;

/** 회원가입 요청 (POST /api/v1/members). memberId는 메일 인증을 먼저 마쳐야 한다. memberPhone은 비울 수 있고, 적으면 SMS 인증을 먼저 마쳐야 한다 (#361) */
public record MemberSignupDto(
        @NotBlank @Email @Size(max = EmailAddress.MAX_LENGTH, message = EmailAddress.MAX_LENGTH_MESSAGE) String memberId, // 이메일 = 아이디
        @NotBlank @Pattern(regexp = PasswordPolicy.PATTERN, message = PasswordPolicy.MESSAGE) String memberPw, // 비밀번호(평문)
        @NotBlank @Pattern(regexp = NicknamePolicy.PATTERN, message = NicknamePolicy.MESSAGE) String nickname,
        @Schema(nullable = true) String memberPhone,
        @NotNull(message = AGREE_MESSAGE) @AssertTrue(message = AGREE_MESSAGE) Boolean agreed) {

    static final String AGREE_MESSAGE = "이용약관에 동의하고 만 14세 이상이어야 가입할 수 있습니다.";

    public MemberSignupDto {
        memberId = EmailAddress.normalize(memberId); // 인증을 마친 이메일과 같은 모양이어야 한다
        memberPhone = StringUtils.hasText(memberPhone) ? memberPhone.strip() : null;
    }
}
