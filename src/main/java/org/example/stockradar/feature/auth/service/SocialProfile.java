package org.example.stockradar.feature.auth.service;

/**
 * 소셜 제공자가 준 사용자 정보.
 * emailVerified: 제공자가 이메일 소유를 확인했는지. 확인되지 않은 이메일은 회원을 찾거나 아이디로 쓰지 않는다 (#80)
 */
public record SocialProfile(String provider, String providerId, String email, boolean emailVerified, String name) {
}
