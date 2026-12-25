-- 테크 뉴스 (#271, ADR 0028). 기사 본문과 사진은 옮기지 않고 링크와 직접 쓴 한 줄 소개만 둔다.
-- url은 대소문자가 다르면 다른 주소라 글자 그대로 비교한다 (utf8mb4_bin).
-- featured가 1인 뉴스는 많아야 하나다. 올릴 때 앞의 것을 0으로 바꾼다 (NewsService). 색인을 두지 않은 이유도 거기에 있다
CREATE TABLE news (
    news_id    BIGINT       NOT NULL AUTO_INCREMENT,
    url        VARCHAR(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL COMMENT '기사 주소 (http, https)',
    title      VARCHAR(100) NOT NULL,
    source     VARCHAR(50)  NOT NULL COMMENT '매체 이름',
    category   ENUM ('NEWS','GUIDE','COMPARE','AI') NOT NULL,
    summary    VARCHAR(200) NOT NULL COMMENT '직접 쓴 한 줄 소개',
    featured   BOOLEAN      NOT NULL DEFAULT FALSE COMMENT '뉴스 화면 맨 위에 크게 보이는 뉴스',
    created_at DATETIME(6)  NOT NULL COMMENT '올린 때 (기사가 나온 때가 아니다)',
    PRIMARY KEY (news_id),
    UNIQUE KEY uk_news_url (url)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
