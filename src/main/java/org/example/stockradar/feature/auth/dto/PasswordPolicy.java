package org.example.stockradar.feature.auth.dto;

/**
 * 새 비밀번호 규칙 (회원가입·비밀번호 재설정, #81).
 * 영문·숫자·특수문자(공백 제외 ASCII) 8~72자, 영문과 숫자를 하나 이상.
 * ASCII만 받아서 BCrypt가 쓰는 72바이트를 넘지 않는다 (StrictBCryptPasswordEncoder).
 */
public final class PasswordPolicy {

    public static final String PATTERN = "^(?=.*[A-Za-z])(?=.*[0-9])[\\x21-\\x7E]{8,72}$";
    public static final String MESSAGE = "비밀번호는 영문·숫자·특수문자 8~72자로, 영문과 숫자를 하나 이상 넣어 주세요. (공백·한글 불가)";

    private PasswordPolicy() {
    }
}
