package org.example.stockradar.feature.board.dto;

import java.util.UUID;

/** 글에 붙이는 사진 (#275). 주소는 /api/v1/images/{imageId}. 크기는 화면이 자리를 미리 잡는 데 쓴다 */
public record BoardImageDto(UUID imageId, int width, int height) {
}
