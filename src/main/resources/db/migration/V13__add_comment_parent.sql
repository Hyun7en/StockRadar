-- 댓글의 답글 (#259). 한 단계만 단다. NULL이면 글에 바로 쓴 댓글이고, 전에 쓴 댓글은 모두 NULL이다.
-- 댓글을 지워도 줄은 남으므로(deleted_at) 외래 키에 걸리는 것은 글을 완전히 지울 때뿐이고, 그때는 답글을 먼저 지운다 (BoardService)
ALTER TABLE comments
    ADD COLUMN parent_id BIGINT NULL COMMENT '답글이면 어느 댓글의 답글인지',
    ADD CONSTRAINT fk_comments_parent FOREIGN KEY (parent_id) REFERENCES comments (comment_id);
