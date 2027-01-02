package org.example.stockradar.feature.board.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Builder;
import org.example.stockradar.feature.board.entity.BoardCategory;
import org.hibernate.validator.constraints.UniqueElements;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.UUID;

/**
 * @author Hyun7en
 */

@Builder
public record BoardRequestDto(
        @NotBlank(message = "제목은 필수입니다.")
        @Size(max = 100, message = "제목은 100자까지 쓸 수 있습니다.")
        String boardTitle,

        // 게시글 상세 내용을 담는 필드 (BoardContent와 연계)
        @NotBlank(message = "내용은 필수입니다.")
        @Size(max = 10_000, message = "내용은 10000자까지 쓸 수 있습니다.") // 컬럼이 TEXT(64KB)라 넘으면 저장하다 실패한다 (#205)
        String content,

        @NotNull(message = "말머리를 골라 주세요.")
        BoardCategory category,

        @Schema(nullable = true, description = "글의 모델 slug (예: rtx5070). null이면 모델을 연결하지 않는다")
        String model,

        /** 회원 글에 붙일 사진 (#275). null이면 사진을 다루지 않는 화면이 보낸 것이라 그대로 둔다 */
        @Size(max = 4, message = "사진은 4장까지 붙일 수 있습니다.")
        @UniqueElements(message = "같은 사진을 두 번 붙일 수 없습니다.")
        @Schema(nullable = true, description = "글에 붙일 사진 번호를 보여 줄 순서대로. 고칠 때 빠진 사진은 뗀다. null이면 사진을 그대로 둔다. 비회원 글에는 넣을 수 없다")
        List<@NotNull UUID> imageIds,

        /** 비회원 작성 (#215). 로그인했으면 무시한다. 규칙은 BoardWriteGuard에서 본다 */
        @Schema(nullable = true, description = "비회원 닉네임. 로그인했으면 무시한다")
        String guestNickname,

        /** 비회원 글을 쓸 때 정하고, 고칠 때 확인한다. 응답·로그에 나오지 않는다 */
        @Schema(nullable = true, description = "비회원 글 비밀번호. 쓸 때 정하고 고칠 때 확인한다")
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        String guestPassword,

        /** 회원이 자기 글을 고칠 때. 고칠 때도 확인하도록 켜 두었으면 필요하다 (#364). 응답·로그에 나오지 않는다 */
        @Schema(nullable = true, description = "회원 글을 고칠 때의 계정 비밀번호. 고칠 때도 확인하도록 켠 회원만 필요하다")
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        String accountPassword) {

    /** 말머리가 자유인 글 (테스트에서 쓴다) */
    public BoardRequestDto(String boardTitle, String content) {
        this(boardTitle, content, BoardCategory.FREE, null, null, null, null, null);
    }

    /** 로그인하지 않은 사람이 비회원으로 쓰려는 것인지. 둘 다 없으면 로그인이 풀린 회원으로 본다 */
    public boolean hasGuestInfo() {
        return StringUtils.hasText(guestNickname) || StringUtils.hasText(guestPassword);
    }

    /** 비밀번호가 로그에 남지 않게 */
    @Override
    public String toString() {
        return "BoardRequestDto[boardTitle=" + boardTitle + ", content=" + content + ", category=" + category + ", model=" + model + ", imageIds=" + imageIds + ", guestNickname=" + guestNickname + "]";
    }
}
