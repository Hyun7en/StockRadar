-- 목표가 이하로 다시 들어온 알림을 발송 기록에 남긴다 (#324)
-- notification_outbox.type은 STOCK_CHANGE로 적으므로 바꾸지 않는다
ALTER TABLE notification_log
    MODIFY COLUMN type ENUM ('REGISTRATION','STOCK_CHANGE','TARGET_PRICE','RESTOCK_AT_TARGET') NOT NULL;
