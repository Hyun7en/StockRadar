-- 탈퇴한 이메일과 소셜 계정으로 30일 동안 다시 가입하지 못하게 한다 (#367, ADR 0017).
-- 원래 이메일과 계정 번호는 남기지 않고, 회원 번호와도 잇지 않는다
CREATE TABLE withdrawn_account (
    key_hash      CHAR(64) NOT NULL COMMENT '이메일이나 소셜 계정 번호를 서버 키로 바꾼 값 (HMAC-SHA256, 16진수)',
    blocked_until DATE     NOT NULL COMMENT '이날부터 다시 가입할 수 있다. 지난 줄은 매일 지운다',
    PRIMARY KEY (key_hash),
    KEY idx_withdrawn_account_until (blocked_until)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
