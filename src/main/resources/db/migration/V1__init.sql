-- StockRadar 초기 스키마 (이슈 #1 Step 3 DB 재설계)
-- 상품: product(모델) 1 ─ N product_store(판매처별 URL·재고·현재가) 1 ─ N price_history(가격 변동 이력)

-- ───────────── 회원 ─────────────
CREATE TABLE member (
    member_code      BIGINT       NOT NULL AUTO_INCREMENT,
    member_id        VARCHAR(50)  NOT NULL,
    member_pw        VARCHAR(255) NOT NULL,
    user_name        VARCHAR(255) NOT NULL,
    member_phone     VARCHAR(255),
    role             ENUM ('ADMIN','MEMBER') NOT NULL,
    created_at       DATETIME(6)  NOT NULL,
    last_modified_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (member_code),
    CONSTRAINT uk_member_member_id UNIQUE (member_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE notification_settings (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    member_code BIGINT,
    channel     ENUM ('DISCORD','EMAIL','SMS','WEB_PUSH'),
    enabled     BIT    NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_notification_settings_member FOREIGN KEY (member_code) REFERENCES member (member_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ───────────── 상품 ─────────────
CREATE TABLE category (
    category_id   BIGINT       NOT NULL AUTO_INCREMENT,
    category_name VARCHAR(255) NOT NULL,
    PRIMARY KEY (category_id),
    CONSTRAINT uk_category_name UNIQUE (category_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE store (
    store_id   INT         NOT NULL AUTO_INCREMENT,
    store_name VARCHAR(50) NOT NULL,
    PRIMARY KEY (store_id),
    CONSTRAINT uk_store_name UNIQUE (store_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 판매처와 무관한 상품(모델). model_name이 판매처 상품을 묶는 기준
CREATE TABLE product (
    product_id   BIGINT       NOT NULL AUTO_INCREMENT,
    category_id  BIGINT,
    product_name VARCHAR(255) NOT NULL,
    model_name   VARCHAR(255) NOT NULL,
    PRIMARY KEY (product_id),
    CONSTRAINT uk_product_model_name UNIQUE (model_name),
    CONSTRAINT fk_product_category FOREIGN KEY (category_id) REFERENCES category (category_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 판매처별 상품 (기존 stock_status + price 통합)
CREATE TABLE product_store (
    product_store_id           BIGINT       NOT NULL AUTO_INCREMENT,
    product_id                 BIGINT       NOT NULL,
    store_id                   INT          NOT NULL,
    product_url                VARCHAR(768) NOT NULL,
    availability               INT          NOT NULL COMMENT '0: 재고 없음, 1: 재고 있음',
    current_price              BIGINT,
    last_updated               DATETIME(6)  NOT NULL,
    last_notified_availability INT COMMENT '마지막 알림 발송 시점의 재고 상태 (변화 감지용)',
    last_notified_at           DATETIME(6),
    PRIMARY KEY (product_store_id),
    CONSTRAINT uk_product_store_url UNIQUE (product_url),
    CONSTRAINT fk_product_store_product FOREIGN KEY (product_id) REFERENCES product (product_id),
    CONSTRAINT fk_product_store_store FOREIGN KEY (store_id) REFERENCES store (store_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 가격이 바뀔 때만 저장, 30일 지난 행은 PriceHistoryCleanupScheduler가 삭제
CREATE TABLE price_history (
    price_history_id BIGINT      NOT NULL AUTO_INCREMENT,
    product_store_id BIGINT      NOT NULL,
    price            BIGINT      NOT NULL,
    recorded_at      DATETIME(6) NOT NULL,
    PRIMARY KEY (price_history_id),
    INDEX idx_price_history_store_recorded (product_store_id, recorded_at),
    CONSTRAINT fk_price_history_product_store FOREIGN KEY (product_store_id) REFERENCES product_store (product_store_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ───────────── 관심상품 / 알림 ─────────────
CREATE TABLE interest_products (
    id               BIGINT NOT NULL AUTO_INCREMENT,
    member_code      BIGINT NOT NULL,
    product_store_id BIGINT NOT NULL,
    created_at       DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_interest_member_product_store UNIQUE (member_code, product_store_id),
    CONSTRAINT fk_interest_products_member FOREIGN KEY (member_code) REFERENCES member (member_code),
    CONSTRAINT fk_interest_products_product_store FOREIGN KEY (product_store_id) REFERENCES product_store (product_store_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 알림 발송 이력 (기존 notifications + member_notifications + notification_logs 통합)
CREATE TABLE notification_log (
    notification_log_id BIGINT      NOT NULL AUTO_INCREMENT,
    member_code         BIGINT      NOT NULL,
    product_store_id    BIGINT      NOT NULL,
    type                ENUM ('REGISTRATION','STOCK_CHANGE') NOT NULL,
    channel             ENUM ('DISCORD','EMAIL','SMS','WEB_PUSH') NOT NULL,
    status              ENUM ('FAILED','PENDING','SENT') NOT NULL,
    error_message       VARCHAR(500),
    created_at          DATETIME(6) NOT NULL,
    PRIMARY KEY (notification_log_id),
    INDEX idx_notification_log_member_created (member_code, created_at),
    CONSTRAINT fk_notification_log_member FOREIGN KEY (member_code) REFERENCES member (member_code),
    CONSTRAINT fk_notification_log_product_store FOREIGN KEY (product_store_id) REFERENCES product_store (product_store_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ───────────── 게시판 ─────────────
CREATE TABLE board (
    board_id      BIGINT       NOT NULL AUTO_INCREMENT,
    member_code   BIGINT,
    board_title   VARCHAR(100) NOT NULL,
    view_count    BIGINT DEFAULT 0 NOT NULL,
    comment_count BIGINT DEFAULT 0 NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6),
    deleted_at    DATETIME(6),
    PRIMARY KEY (board_id),
    CONSTRAINT fk_board_member FOREIGN KEY (member_code) REFERENCES member (member_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE board_content (
    content_id BIGINT NOT NULL AUTO_INCREMENT,
    board_id   BIGINT,
    content    TEXT   NOT NULL,
    PRIMARY KEY (content_id),
    CONSTRAINT uk_board_content_board UNIQUE (board_id),
    CONSTRAINT fk_board_content_board FOREIGN KEY (board_id) REFERENCES board (board_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE comments (
    comment_id BIGINT       NOT NULL AUTO_INCREMENT,
    board_id   BIGINT,
    member_id  BIGINT COMMENT 'member.member_code 참조',
    content    VARCHAR(225) NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    updated_at DATETIME(6),
    deleted_at DATETIME(6),
    PRIMARY KEY (comment_id),
    CONSTRAINT fk_comments_board FOREIGN KEY (board_id) REFERENCES board (board_id),
    CONSTRAINT fk_comments_member FOREIGN KEY (member_id) REFERENCES member (member_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ───────────── 고객문의 ─────────────
CREATE TABLE customer_inquiry (
    inquiry_id       BIGINT       NOT NULL AUTO_INCREMENT,
    member_id        BIGINT COMMENT 'member.member_code 참조',
    inquiry_title    VARCHAR(255) NOT NULL,
    inquiry_content  VARCHAR(255) NOT NULL,
    inquiry_category INT          NOT NULL,
    inquiry_status   INT          NOT NULL,
    inquiry_url      VARCHAR(255),
    created_at       DATETIME DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (inquiry_id),
    CONSTRAINT fk_customer_inquiry_member FOREIGN KEY (member_id) REFERENCES member (member_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 기존 customer_inquiry_processiong (오타 수정)
CREATE TABLE inquiry_processing (
    processing_id      BIGINT       NOT NULL AUTO_INCREMENT,
    inquiry_id         BIGINT,
    processing_title   VARCHAR(255) NOT NULL,
    processing_content VARCHAR(255) NOT NULL,
    finish_time        DATETIME DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (processing_id),
    CONSTRAINT uk_inquiry_processing_inquiry UNIQUE (inquiry_id),
    CONSTRAINT fk_inquiry_processing_inquiry FOREIGN KEY (inquiry_id) REFERENCES customer_inquiry (inquiry_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
