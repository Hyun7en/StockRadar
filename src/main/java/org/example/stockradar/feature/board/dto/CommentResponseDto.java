package org.example.stockradar.feature.board.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.List;

/**
 * @author Hyun7en
 */

@Builder
public record CommentResponseDto(
        long commentId,
        String content,
        LocalDateTime createdAt,
        /** 쓴 사람이 고친 때. 고친 적이 없으면 null (#344) */
        @Schema(nullable = true)
        LocalDateTime updatedAt,

        //작성자 정보
        String nickname,
        /** 요청한 회원이 작성자인지 (수정·삭제 버튼 표시용) */
        boolean mine,

        /** 비회원이 쓴 댓글인지 (#215). 고치거나 지울 때 댓글 비밀번호를 받는다 */
        boolean guest,

        /** 글을 쓴 회원의 댓글인지 (#338). 비회원은 닉네임만 같으면 남이 흉내 낼 수 있어 늘 false다 */
        boolean postWriter,

        /** 지운 댓글인데 답글이 남아 자리만 보여 준다 (#259). 이때 내용과 닉네임은 빈 글자이고 mine과 guest는 false다 */
        boolean deleted,

        /** 답글. 오래된 순. 답글에는 늘 비어 있다 */
        List<CommentResponseDto> replies) {

    public CommentResponseDto {
        if (replies == null) {
            replies = List.of();
        }
    }
}
