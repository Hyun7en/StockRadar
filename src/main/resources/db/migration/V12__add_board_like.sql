-- 글 추천 (#257). 한 사람이 한 글에 한 번이라 (글, 회원)이 기본 키다.
-- 글을 완전히 지우면(3개월 뒤) 추천도 함께 지워진다. 회원은 지우기 전에 추천 수를 줄여야 해서 함께 지우지 않는다 (MemberWithdrawalService)
CREATE TABLE board_like (
    board_id    BIGINT      NOT NULL,
    member_code BIGINT      NOT NULL,
    created_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (board_id, member_code),
    CONSTRAINT fk_board_like_board FOREIGN KEY (board_id) REFERENCES board (board_id) ON DELETE CASCADE,
    CONSTRAINT fk_board_like_member FOREIGN KEY (member_code) REFERENCES member (member_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

ALTER TABLE board
    ADD COLUMN like_count BIGINT NOT NULL DEFAULT 0 COMMENT '추천 수. board_like의 줄 수와 같다';
