-- 게시판 목록·검색은 지우지 않은 글을 최신순으로 10개씩 읽는다 (#154).
-- created_at을 DESC로 두어야 MySQL이 정렬 없이 읽으면서 제목 조건도 인덱스 안에서 거른다. 개수도 인덱스만 읽어 센다
CREATE INDEX idx_board_list ON board (deleted_at, created_at DESC, board_title);
