package org.example.stockradar.feature.board.dto;

/** 추천하거나 취소한 뒤의 추천 수와 내가 추천했는지 (#257) */
public record BoardLikeDto(long likeCount, boolean liked) {
}
