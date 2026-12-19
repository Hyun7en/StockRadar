package org.example.stockradar.feature.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.example.stockradar.feature.auth.entity.Member;

import java.util.List;

/** 내 정보 (GET/PATCH /api/v1/members/me). 본인에게만 내려간다. hasPassword: 소셜 로그인으로만 가입했으면 false */
public record ProfileResponse(String memberId, String userName, @Schema(nullable = true) String memberPhone,
                              List<String> linkedProviders, boolean hasPassword) {

    public static ProfileResponse from(Member member) {
        return new ProfileResponse(member.getMemberId(), member.getUserName(), member.getMemberPhone(),
                member.linkedProviders(), member.hasPassword());
    }
}
