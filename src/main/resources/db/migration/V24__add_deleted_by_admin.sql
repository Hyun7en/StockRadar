-- 관리자가 지운 글과 댓글만 되살릴 수 있게 누가 지웠는지 남긴다 (#353)
-- 전에 지운 것은 누가 지웠는지 알 수 없어 0으로 두고, 되살리지 않는다
ALTER TABLE board
    ADD COLUMN deleted_by_admin BOOLEAN NOT NULL DEFAULT FALSE COMMENT '관리자가 지웠으면 1. 쓴 사람이 지웠거나 되살렸으면 0';

ALTER TABLE comments
    ADD COLUMN deleted_by_admin BOOLEAN NOT NULL DEFAULT FALSE COMMENT '관리자가 지웠으면 1. 쓴 사람이 지웠거나 되살렸으면 0';
