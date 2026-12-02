package org.example.stockradar.feature.board.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * @author Hyun7en
 */

@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data
public class BoardRequestDto {

    @NotBlank(message = "제목은 필수입니다.")
    @Size(max = 100, message = "제목은 100자까지 쓸 수 있습니다.")
    private String boardTitle;

    // 게시글 상세 내용을 담는 필드 (BoardContent와 연계)
    @NotBlank(message = "내용은 필수입니다.")
    private String content;

}
