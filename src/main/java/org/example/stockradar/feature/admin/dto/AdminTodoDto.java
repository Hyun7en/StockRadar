package org.example.stockradar.feature.admin.dto;

/** 관리자가 처리할 것의 수 (#389). reports는 신고된 글과 댓글의 수라 신고 목록의 줄 수와 같다 */
public record AdminTodoDto(long inquiries, long reports) {
}
