-- 뉴스의 관련 모델, 기사가 나온 날짜, "이 기사에서 볼 수 있는 것" (#359, ADR 0028)
-- model은 board.model처럼 TrackedModel의 slug를 글자로 둔다. 추적 모델에서 빠져도 그 뉴스를 읽을 수 있어야 한다
ALTER TABLE news
    ADD COLUMN model        VARCHAR(20)  NULL COMMENT '관련 모델 (slug). 없으면 NULL',
    ADD COLUMN published_on DATE         NULL COMMENT '기사가 나온 날짜',
    ADD COLUMN points       VARCHAR(200) NULL COMMENT '이 기사에서 볼 수 있는 것. 줄바꿈으로 나눈 세 줄까지',
    ADD INDEX idx_news_model (model, news_id);

-- 전에 올린 뉴스는 나온 날짜를 몰라 올린 날짜로 채운다
UPDATE news SET published_on = DATE(created_at);

ALTER TABLE news
    MODIFY COLUMN published_on DATE NOT NULL COMMENT '기사가 나온 날짜';
