-- 글과 댓글 신고 (#265). 대상은 글이나 댓글 하나다.
-- 회원은 같은 대상을 한 번만 신고한다 (UNIQUE). 비회원은 member_code가 NULL이라 여기 걸리지 않고 Redis로 하루 막는다.
-- 글이나 댓글을 완전히 지우면(3개월 뒤) 신고도 함께 지워진다. 탈퇴하면 회원과 이메일을 비운다 (MemberWithdrawalService)
CREATE TABLE report (
    report_id   BIGINT       NOT NULL AUTO_INCREMENT,
    board_id    BIGINT       NULL COMMENT '신고한 글. 댓글을 신고했으면 NULL',
    comment_id  BIGINT       NULL COMMENT '신고한 댓글이나 답글. 글을 신고했으면 NULL',
    member_code BIGINT       NULL COMMENT '신고한 회원. 비회원, 탈퇴는 NULL',
    reason      ENUM ('SPAM','ABUSE','PRIVACY','COPYRIGHT','ILLEGAL','OTHER') NOT NULL,
    detail      VARCHAR(500) NULL COMMENT '자세한 내용 (선택)',
    email       VARCHAR(100) NULL COMMENT '결과를 받을 이메일 (선택). 처리하면 지운다',
    created_at  DATETIME(6)  NOT NULL,
    resolved_at DATETIME(6)  NULL COMMENT 'NULL이면 처리하지 않은 신고',
    result      ENUM ('DELETED','KEPT') NULL COMMENT '지움, 문제없음',
    PRIMARY KEY (report_id),
    UNIQUE KEY uk_report_board_member (board_id, member_code),
    UNIQUE KEY uk_report_comment_member (comment_id, member_code),
    KEY idx_report_open (resolved_at),
    CONSTRAINT fk_report_board FOREIGN KEY (board_id) REFERENCES board (board_id) ON DELETE CASCADE,
    CONSTRAINT fk_report_comment FOREIGN KEY (comment_id) REFERENCES comments (comment_id) ON DELETE CASCADE,
    CONSTRAINT fk_report_member FOREIGN KEY (member_code) REFERENCES member (member_code),
    CONSTRAINT ck_report_target CHECK ((board_id IS NULL) <> (comment_id IS NULL)),
    CONSTRAINT ck_report_result CHECK ((resolved_at IS NULL) = (result IS NULL))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
