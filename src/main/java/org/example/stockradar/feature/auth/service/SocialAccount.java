package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.dto.EmailAddress;

/** 가입할 소셜 계정. memberId는 이 계정으로 가입하면 쓸 아이디 */
public record SocialAccount(String provider, String providerId, String memberId) {

    /**
     * 인증된 이메일만 아이디로 쓰고, 아니면 제공자 ID로 아이디를 만든다.
     * ASCII 밖 글자가 있으면 비슷한 주소의 다른 회원이 찾아질 수 있어 이메일을 쓰지 않는다 (#174)
     * 아이디 칸(50자)보다 긴 이메일도 쓰지 않는다 (#222)
     */
    static SocialAccount of(SocialProfile profile) {
        String email = EmailAddress.normalize(profile.email());
        String memberId = profile.emailVerified() && email != null && EmailAddress.isAscii(email)
                && email.length() <= EmailAddress.MAX_LENGTH
                ? email
                : profile.provider() + "_" + profile.providerId();
        return new SocialAccount(profile.provider(), profile.providerId(), memberId);
    }

    /** 아이디로 쓸 이메일. 제공자 ID로 만든 아이디면 null */
    String email() {
        return memberId.contains("@") ? memberId : null;
    }
}
