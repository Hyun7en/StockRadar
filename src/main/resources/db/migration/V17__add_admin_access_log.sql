-- 관리자 접속기록 (#283, ADR 0030). 관리자 API(/api/v1/admin/**)를 부를 때마다 한 줄. 1년 뒤 지운다 (AdminAccessLogCleanupScheduler).
-- 관리자가 탈퇴해도 남아야 하고 탈퇴를 막으면 안 되므로 member_code에 외래 키를 걸지 않는다
CREATE TABLE admin_access_log (
    admin_access_log_id BIGINT       NOT NULL AUTO_INCREMENT,
    member_code         BIGINT       NOT NULL COMMENT '요청한 관리자의 회원 번호',
    accessed_at         DATETIME(6)  NOT NULL,
    ip                  VARCHAR(45)  NOT NULL,
    method              VARCHAR(10)  NOT NULL,
    path                VARCHAR(500) NOT NULL COMMENT '쿼리까지. 어느 글, 댓글, 문의인지는 여기 있는 번호로 안다. 길면 자른다',
    PRIMARY KEY (admin_access_log_id),
    KEY idx_admin_access_log_accessed_at (accessed_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
