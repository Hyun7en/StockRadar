-- 실명 대신 고정 닉네임 (#199, ADR 0022). 이름은 게시판에 표시할 때만 쓰여서 지운다.
-- 기존 회원은 실명이 드러나지 않게 '회원 + 회원 번호'로 시작하고, 내 정보에서 바꿀 수 있다
ALTER TABLE member
    ADD COLUMN nickname VARCHAR(20) NULL COMMENT '게시판에 보이는 이름. 대소문자만 다르면 같은 닉네임으로 본다' AFTER member_pw;

UPDATE member SET nickname = CONCAT('회원', member_code);

ALTER TABLE member
    MODIFY COLUMN nickname VARCHAR(20) NOT NULL COMMENT '게시판에 보이는 이름. 대소문자만 다르면 같은 닉네임으로 본다',
    ADD CONSTRAINT uk_member_nickname UNIQUE (nickname),
    DROP COLUMN user_name;
