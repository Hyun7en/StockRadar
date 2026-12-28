-- 같은 알림을 두 번 보내지 않게 이벤트 번호를 남긴다 (#311, ADR 0031). 한 이벤트가 채널마다 따로 발송되므로 채널까지 합쳐 유일하다.
-- 전에 남긴 이력과 번호가 없는 전 메시지는 NULL이다 (NULL끼리는 겹쳐도 된다)
ALTER TABLE notification_log
    ADD COLUMN event_id VARCHAR(36) NULL COMMENT '알림 이벤트 번호(UUID)' AFTER notification_log_id,
    ADD CONSTRAINT uk_notification_log_event_channel UNIQUE (event_id, channel);
