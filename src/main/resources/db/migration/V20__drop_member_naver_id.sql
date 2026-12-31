-- 네이버 로그인을 없앤다 (#316)
ALTER TABLE member
    DROP INDEX uk_member_naver_id,
    DROP COLUMN naver_id;
