package org.example.stockradar.feature.board.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * @author Hyun7en
 */

@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data
public class CommentResponseDto {

    private long commentId;
    private String content;
    private LocalDateTime createdAt;
    @Schema(nullable = true)
    private LocalDateTime updatedAt;

    //작성자 정보
    private String nickname;
    /** 요청한 회원이 작성자인지 (삭제 버튼 표시용) */
    private boolean mine;

    /** 비회원이 쓴 댓글인지 (#215). 지울 때 댓글 비밀번호를 받는다 */
    private boolean guest;

}
