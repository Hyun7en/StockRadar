-- 글에 붙이는 사진 (#275). 파일은 디스크에 {image_id}.jpg로 둔다 (ADR 0029).
-- 글을 완전히 지우면(3개월 뒤) 어느 글에도 붙지 않은 사진이 되고, 그런 사진은 24시간 뒤 파일과 함께 지운다 (BoardImageService).
-- 탈퇴하면 올린 회원만 비운다 (MemberWithdrawalService)
CREATE TABLE board_image (
    image_id      CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '서버가 만든 UUID. 파일 이름과 주소에 쓴다',
    member_code   BIGINT      NULL COMMENT '올린 회원. 탈퇴는 NULL',
    board_id      BIGINT      NULL COMMENT '붙은 글. NULL이면 아직 안 붙었거나 뗀 사진',
    display_order INT         NULL COMMENT '글 안에서의 순서 (0부터)',
    width         INT         NOT NULL,
    height        INT         NOT NULL,
    size_bytes    BIGINT      NOT NULL COMMENT '파일 크기. 전체 용량을 셀 때 쓴다',
    unattached_at DATETIME(6) NOT NULL COMMENT '올린 때나 마지막으로 글에서 뗀 때. 붙지 않은 사진을 지울 때만 본다',
    PRIMARY KEY (image_id),
    KEY idx_board_image_board (board_id, unattached_at),
    CONSTRAINT fk_board_image_board FOREIGN KEY (board_id) REFERENCES board (board_id) ON DELETE SET NULL,
    CONSTRAINT fk_board_image_member FOREIGN KEY (member_code) REFERENCES member (member_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
