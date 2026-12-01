-- Discord DM 알림을 보내려면 회원의 Discord 사용자 ID가 필요하다 (#35)
-- Discord로 로그인하면 저장된다. 다른 방식으로 가입한 회원은 NULL (Discord 알림을 건너뜀)
ALTER TABLE member
    ADD COLUMN discord_user_id VARCHAR(32) NULL AFTER member_phone,
    ADD CONSTRAINT uk_member_discord_user_id UNIQUE (discord_user_id);
