-- 닉네임은 30일에 한 번 바꾸고, 바꾸기 전 닉네임은 30일 동안 다른 사람이 쓰지 못한다 (#362, ADR 0022).
-- 지금까지 바꾼 때는 알 수 없으므로 NULL로 두고, 있던 회원도 한 번은 바로 바꿀 수 있다
ALTER TABLE member
    ADD COLUMN nickname_changed_at DATETIME(6) NULL COMMENT '마지막으로 닉네임을 바꾼 때. 가입한 뒤 바꾼 적이 없으면 NULL' AFTER nickname;

CREATE TABLE nickname_hold (
    nickname    VARCHAR(20) NOT NULL COMMENT '바꾸기 전 닉네임. member.nickname처럼 대소문자만 다르면 같은 닉네임으로 본다',
    member_code BIGINT      NOT NULL COMMENT '예전 주인. 탈퇴하면 함께 지워진다',
    held_until  DATETIME(6) NOT NULL COMMENT '이때부터 다른 사람이 쓸 수 있다. 지난 줄은 매일 지운다',
    PRIMARY KEY (nickname),
    KEY idx_nickname_hold_until (held_until),
    CONSTRAINT fk_nickname_hold_member FOREIGN KEY (member_code) REFERENCES member (member_code) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
