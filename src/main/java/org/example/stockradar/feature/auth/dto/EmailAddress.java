package org.example.stockradar.feature.auth.dto;

import java.util.Locale;

/**
 * 아이디로 쓰는 이메일의 형식 (#174).
 * DB는 대소문자와 악센트를 무시하고 아이디를 찾으므로(utf8mb4_unicode_ci) é가 든 주소로도 e인 회원이 찾아진다.
 * 그래서 새 아이디는 소문자로 맞추고, ASCII 밖 글자가 든 이메일은 아이디로 쓰지 않는다.
 */
public final class EmailAddress {

    public static final String ASCII = "^[\\x21-\\x7E]*$";
    public static final String ASCII_MESSAGE = "이메일은 영문·숫자·기호로 입력하세요.";
    public static final int MAX_LENGTH = 50; // member.member_id (#222)
    static final String MAX_LENGTH_MESSAGE = "이메일은 50자까지 쓸 수 있습니다.";

    private EmailAddress() {
    }

    public static String normalize(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    public static boolean isAscii(String email) {
        return email.matches(ASCII);
    }
}
