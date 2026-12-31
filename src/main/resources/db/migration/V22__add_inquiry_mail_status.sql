-- 문의 답변 메일을 뒤에서 보내고 결과를 남긴다 (#336)
-- 전에 보낸 답변은 갔는지 알 수 없으므로 NULL로 둔다
ALTER TABLE inquiry_processing
    ADD COLUMN mail_status       ENUM ('SENDING','SENT','FAILED') NULL COMMENT 'NULL이면 상태를 남기기 전의 답변',
    ADD COLUMN mail_requested_at DATETIME(6) NULL COMMENT '메일을 보내기 시작한 때';
