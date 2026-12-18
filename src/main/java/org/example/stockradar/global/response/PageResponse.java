package org.example.stockradar.global.response;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * 페이지 응답. Spring Data의 PageImpl을 그대로 JSON으로 내보내면 모양이 보장되지 않아(경고 로그),
 * 화면이 쓰는 필드만 고정한다 (#127). number는 0부터.
 */
public record PageResponse<T>(List<T> content, int number, int size, long totalElements, int totalPages,
                              boolean first, boolean last) {

    public static <T> PageResponse<T> of(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages(), page.isFirst(), page.isLast());
    }
}
