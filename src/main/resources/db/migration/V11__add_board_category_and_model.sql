-- 글의 말머리와 모델 (#255). 전에 쓴 글은 자유가 된다.
-- model은 TrackedModel의 slug(예: rtx5070)를 글자로 둔다. 추적 모델에서 빠져도 그 글을 읽을 수 있어야 한다.
-- 목록 조건에 말머리와 모델이 늘어, 행을 읽지 않고 인덱스 안에서 거르고 세도록 idx_board_list(V6)에 함께 넣는다
ALTER TABLE board
    ADD COLUMN category ENUM ('RESTOCK','QUESTION','REVIEW','FREE') NOT NULL DEFAULT 'FREE' COMMENT '말머리',
    ADD COLUMN model    VARCHAR(20) NULL COMMENT '글의 모델 (slug). 고르지 않으면 NULL',
    DROP INDEX idx_board_list,
    ADD INDEX idx_board_list (deleted_at, created_at DESC, board_title, category, model);
