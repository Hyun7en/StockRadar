package org.example.stockradar.feature.auth.service;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RoutingOAuth2UserServiceTest {

    @Test
    void 디스코드는_verified가_true일_때만_인증된_이메일() {
        assertThat(RoutingOAuth2UserService.toProfile("discord", Map.of("id", "d-1", "email", "a@test.com", "verified", true, "username", "a")))
                .isEqualTo(new SocialProfile("discord", "d-1", "a@test.com", true, "a"));
        assertThat(RoutingOAuth2UserService.toProfile("discord", Map.of("id", "d-1", "email", "a@test.com", "verified", false)).emailVerified())
                .isFalse();
        assertThat(RoutingOAuth2UserService.toProfile("discord", Map.of("id", "d-1", "email", "a@test.com")).emailVerified())
                .isFalse();
    }

    @Test
    void 구글은_sub과_email_verified를_쓴다() {
        assertThat(RoutingOAuth2UserService.toProfile("google", Map.of("sub", "g-1", "email", "b@test.com", "email_verified", true, "name", "B")))
                .isEqualTo(new SocialProfile("google", "g-1", "b@test.com", true, "B"));
        assertThat(RoutingOAuth2UserService.toProfile("google", Map.of("sub", "g-1", "email", "b@test.com")).emailVerified())
                .isFalse();
    }

    @Test
    void 네이버는_response_안의_id와_email을_쓴다() {
        assertThat(RoutingOAuth2UserService.toProfile("naver", Map.of("response", Map.of("id", "n-1", "email", "c@test.com", "name", "C"))))
                .isEqualTo(new SocialProfile("naver", "n-1", "c@test.com", true, "C"));
        assertThat(RoutingOAuth2UserService.toProfile("naver", Map.of("response", Map.of("id", "n-1"))).emailVerified())
                .isFalse();
    }
}
