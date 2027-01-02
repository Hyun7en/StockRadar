package org.example.stockradar.feature.board.dto;

import lombok.Builder;

/**
 * @author Hyun7en
 */

@Builder
public record BoardDeleteRequestDto(
        Long boardId,
        String password) {

    /** 비밀번호가 로그에 남지 않게 */
    @Override
    public String toString() {
        return "BoardDeleteRequestDto[boardId=" + boardId + "]";
    }
}
