-- 관심상품 목표가 알림 (#162)
ALTER TABLE interest_products
    ADD COLUMN target_price BIGINT NULL COMMENT '이 가격 이하가 되면 알림. NULL이면 끔',
    ADD COLUMN target_notified_at DATETIME(6) NULL COMMENT '목표가 알림을 보낸 시각. 가격이 목표가보다 오르거나 목표가를 바꾸면 NULL';

ALTER TABLE notification_log
    MODIFY COLUMN type ENUM ('REGISTRATION','STOCK_CHANGE','TARGET_PRICE') NOT NULL;
