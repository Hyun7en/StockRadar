package org.example.stockradar.feature.board.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.springframework.util.StringUtils;

/**
 * @author Hyun7en
 */

@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data
public class CommentRequestDto {
    private Long commentId;
    private Long boardId;
    @NotBlank(message = "댓글 내용을 입력하세요.")
    @Size(max = 225, message = "댓글은 225자까지 쓸 수 있습니다.")
    private String content;

    @Schema(nullable = true, description = "답글을 달 댓글의 번호. 글에 바로 쓰는 댓글이면 null")
    private Long parentId;

    /** 비회원 작성 (#215). 로그인했으면 무시한다. 규칙은 BoardWriteGuard에서 본다 */
    @Schema(nullable = true, description = "비회원 닉네임. 로그인했으면 무시한다")
    private String guestNickname;

    /** 비회원 댓글을 고치거나 지울 때 확인한다. 응답·로그에 나오지 않는다 */
    @Schema(nullable = true, description = "비회원 댓글 비밀번호")
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @ToString.Exclude
    private String guestPassword;

    /** 로그인하지 않은 사람이 비회원으로 쓰려는 것인지. 둘 다 없으면 로그인이 풀린 회원으로 본다 */
    public boolean hasGuestInfo() {
        return StringUtils.hasText(guestNickname) || StringUtils.hasText(guestPassword);
    }
}
