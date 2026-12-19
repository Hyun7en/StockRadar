-- 판매처 목록에서 연속으로 보이지 않은 횟수 (ADR 0014). 다시 수집되면 0으로 돌아간다
ALTER TABLE product_store
    ADD COLUMN missing_count INT NOT NULL DEFAULT 0 COMMENT '목록에서 연속으로 보이지 않은 횟수';
