-- 소셜 로그인을 이메일이 아니라 제공자 고유 ID로 식별한다 (#80)
-- discord_user_id(V2)는 Discord 계정 ID로 그대로 쓴다
ALTER TABLE member
    ADD COLUMN google_id VARCHAR(255) NULL AFTER discord_user_id,
    ADD COLUMN naver_id VARCHAR(255) NULL AFTER google_id,
    ADD CONSTRAINT uk_member_google_id UNIQUE (google_id),
    ADD CONSTRAINT uk_member_naver_id UNIQUE (naver_id);
