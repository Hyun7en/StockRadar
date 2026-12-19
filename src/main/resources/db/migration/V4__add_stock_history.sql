-- 판매처 상품의 재고가 바뀐 시점 (ADR 0013). 바뀔 때만 저장하고, 1년 지난 행은 HistoryCleanupScheduler가 삭제
CREATE TABLE stock_history (
    stock_history_id BIGINT      NOT NULL AUTO_INCREMENT,
    product_store_id BIGINT      NOT NULL,
    availability     INT         NOT NULL COMMENT '0: 재고 없음, 1: 재고 있음',
    recorded_at      DATETIME(6) NOT NULL,
    PRIMARY KEY (stock_history_id),
    INDEX idx_stock_history_store_recorded (product_store_id, recorded_at),
    CONSTRAINT fk_stock_history_product_store FOREIGN KEY (product_store_id) REFERENCES product_store (product_store_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 이미 있는 상품은 마지막으로 확인한 재고를 첫 기록으로 남긴다
INSERT INTO stock_history (product_store_id, availability, recorded_at)
SELECT product_store_id, availability, last_updated FROM product_store;
