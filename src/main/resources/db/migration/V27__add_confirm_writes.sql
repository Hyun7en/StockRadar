-- 내 글과 댓글을 고칠 때도 계정 비밀번호를 확인할지 (#364). 지울 때는 이 값과 상관없이 확인한다 (#216)
ALTER TABLE member
    ADD COLUMN confirm_writes BOOLEAN NOT NULL DEFAULT FALSE COMMENT '글과 댓글을 고칠 때도 비밀번호를 확인' AFTER member_phone;
