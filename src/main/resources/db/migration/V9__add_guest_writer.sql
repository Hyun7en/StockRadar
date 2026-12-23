-- 비회원 글·댓글 (#215, ADR 0023). guest_nickname이 있으면 비회원이 쓴 것이고, 회원 정보(member)는 비어 있다.
-- 비밀번호는 BCrypt로만 남긴다. IP는 관리자만 보고, 작성 3개월 뒤 매일 정리 작업이 지운다
ALTER TABLE board
    ADD COLUMN guest_nickname VARCHAR(20)  NULL COMMENT '비회원 닉네임. 있으면 비회원 글',
    ADD COLUMN guest_password VARCHAR(100) NULL COMMENT '비회원 글 비밀번호 (BCrypt)',
    ADD COLUMN guest_ip       VARCHAR(45)  NULL COMMENT '비회원 작성 IP. 관리자만 보고 3개월 뒤 지운다';

ALTER TABLE comments
    ADD COLUMN guest_nickname VARCHAR(20)  NULL COMMENT '비회원 닉네임. 있으면 비회원 댓글',
    ADD COLUMN guest_password VARCHAR(100) NULL COMMENT '비회원 댓글 비밀번호 (BCrypt)',
    ADD COLUMN guest_ip       VARCHAR(45)  NULL COMMENT '비회원 작성 IP. 관리자만 보고 3개월 뒤 지운다';
