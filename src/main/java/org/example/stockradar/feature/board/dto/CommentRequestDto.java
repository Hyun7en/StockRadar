package org.example.stockradar.feature.board.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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
}
