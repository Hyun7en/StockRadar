package org.example.stockradar.feature.board.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 관리자용 비회원 작성 IP (#215, ADR 0023). 회원 글이거나 3개월이 지나 지웠으면 null */
public record GuestIpResponse(@Schema(nullable = true) String ip) {
}
