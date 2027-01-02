package org.example.stockradar.feature.board.dto;

import lombok.Builder;

/**
 * @author Hyun7en
 */

@Builder
public record CommentDeleteRequestDto(
        Long commentId, // 보지 않는다. 댓글 번호는 주소의 것을 쓴다
        String password) {

    /** 비밀번호가 로그에 남지 않게 */
    @Override
    public String toString() {
        return "CommentDeleteRequestDto[commentId=" + commentId + "]";
    }
}
