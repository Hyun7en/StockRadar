-- 문의와 답변을 사이트에서 보고 고친다 (#342)
-- 답변 제목은 없앴다. 전에 쓴 제목은 남겨 두고, 새 답변은 NULL이다
-- unread: 문의한 사람이 아직 열어 보지 않은 답변. 전에 보낸 답변은 메일로 이미 갔으므로 새 답변으로 보지 않는다
ALTER TABLE inquiry_processing
    MODIFY COLUMN processing_title VARCHAR(255) NULL COMMENT '#342부터 쓰지 않는다',
    ADD COLUMN updated_at DATETIME(6) NULL COMMENT '답변을 고친 때. 고친 적이 없으면 NULL',
    ADD COLUMN unread     BOOLEAN NOT NULL DEFAULT FALSE COMMENT '새 답변. 문의한 사람이 열어 보면 꺼진다';

ALTER TABLE customer_inquiry
    ADD COLUMN updated_at DATETIME(6) NULL COMMENT '문의를 고친 때. 고친 적이 없으면 NULL';

-- 분류를 1 알림, 2 상품과 가격, 3 계정, 4 커뮤니티, 5 기타로 바꾼다. 전의 분류(일반, 기술 지원, 결제, 피드백)는 기타로 모은다
UPDATE customer_inquiry SET inquiry_category = 5 WHERE inquiry_category BETWEEN 1 AND 4;
