package org.example.stockradar.feature.auth.dto;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class NicknamePolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {"레이더", "Radar_01", "회원123456", "열두글자까지쓸수있는닉넴"})
    void 쓸_수_있는_닉네임(String nickname) {
        assertThat(nickname.matches(NicknamePolicy.PATTERN)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"가", "열세글자라서쓸수없는닉네임", "홍 길동", "레이더\u200B", "radar\n", "a@test.com", "<b>hi</b>",
            "관리자", "진짜관리자님", "운영자1", "Admin", "xADMINx", "비회원", "탈퇴한회원"})
    void 쓸_수_없는_닉네임(String nickname) {
        assertThat(nickname.matches(NicknamePolicy.PATTERN)).isFalse();
    }
}
