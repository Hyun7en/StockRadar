-- 알림 설정은 회원·채널마다 한 행 (#218).
-- 지우고 다시 넣던 저장을 동시에 하면 행이 겹쳤다. 겹친 행은 마지막에 넣은 것(가장 큰 id)만 남긴다
DELETE s FROM notification_settings s
JOIN notification_settings newer
  ON newer.member_code = s.member_code AND newer.channel = s.channel AND newer.id > s.id;

ALTER TABLE notification_settings
    ADD CONSTRAINT uk_notification_settings_member_channel UNIQUE (member_code, channel);
