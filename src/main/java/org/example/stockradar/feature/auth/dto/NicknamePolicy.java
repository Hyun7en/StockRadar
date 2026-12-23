package org.example.stockradar.feature.auth.dto;

/**
 * 닉네임 규칙 (회원가입·내 정보, #199). 한글·영문·숫자·밑줄 2~12자.
 * 공백과 특수문자를 막아 "탈퇴한 회원" 같은 화면 문구나 눈에 안 보이는 글자로 남을 흉내 내지 못하게 한다.
 */
public final class NicknamePolicy {

    public static final String PATTERN = "^(?!.*(관리자|운영자|[Aa][Dd][Mm][Ii][Nn]|비회원|탈퇴한))[가-힣A-Za-z0-9_]{2,12}$";
    public static final String MESSAGE = "닉네임은 한글·영문·숫자·밑줄 2~12자로 써 주세요. '관리자', '비회원'처럼 사이트가 쓰는 말은 넣을 수 없습니다.";

    private NicknamePolicy() {
    }
}
