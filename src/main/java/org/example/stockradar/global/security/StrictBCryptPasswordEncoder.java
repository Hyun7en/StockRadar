package org.example.stockradar.global.security;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.nio.charset.StandardCharsets;

/**
 * BCrypt는 비밀번호의 앞 72바이트만 쓴다. 그래서 72바이트가 넘는 입력은 앞부분만 같아도 맞는 것으로 나온다 (CVE-2025-22228).
 * Spring Security 6.4.4+는 encode만 막고 matches는 그대로라, 72바이트가 넘는 입력은 항상 틀린 것으로 본다 (#81).
 * 새 비밀번호의 길이는 가입·재설정 요청 검증(PasswordPolicy)에서 막는다.
 */
public class StrictBCryptPasswordEncoder extends BCryptPasswordEncoder {

    public static final int MAX_BYTES = 72;

    /** Spring Security 7부터 matches는 final이고 null 검사 뒤 이 메서드를 부른다 */
    @Override
    protected boolean matchesNonNull(String rawPassword, String encodedPassword) {
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return false;
        }
        return super.matchesNonNull(rawPassword, encodedPassword);
    }
}
