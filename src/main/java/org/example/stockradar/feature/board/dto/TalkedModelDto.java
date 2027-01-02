package org.example.stockradar.feature.board.dto;

/**
 * 많이 이야기하는 모델 (#338).
 * model은 모델 slug로, 글 목록의 model 조건에 그대로 쓴다. displayName은 화면에 보이는 이름, boardCount는 최근 30일에 쓴 글 수
 */
public record TalkedModelDto(String model, String displayName, long boardCount) {
}
