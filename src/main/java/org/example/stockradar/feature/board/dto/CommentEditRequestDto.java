package org.example.stockradar.feature.board.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 댓글과 답글 고치기 (#344). 닉네임과 부모 댓글은 바꾸지 않는다 */
public record CommentEditRequestDto(
        @NotBlank(message = "댓글 내용을 입력하세요.")
        @Size(max = 225, message = "댓글은 225자까지 쓸 수 있습니다.")
        String content,
        @Schema(nullable = true, description = "비회원 댓글을 쓸 때 정한 비밀번호. 회원 댓글이면 보지 않는다")
        String guestPassword,
        @Schema(nullable = true, description = "회원 댓글을 고칠 때의 계정 비밀번호. 고칠 때도 확인하도록 켠 회원만 필요하다 (#364)")
        String accountPassword) {

    /** 비밀번호가 로그에 남지 않게 */
    @Override
    public String toString() {
        return "CommentEditRequestDto[content=" + content + "]";
    }
}
