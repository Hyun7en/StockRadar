-- 보낼 알림을 재고 상태와 한 트랜잭션으로 적어 두고, 발행하면 지운다 (#313, ADR 0032).
-- 한 행은 관심상품 하나의 아직 발행하지 않은 알림 하나다. 회원, 상품, 채널은 발행할 때 찾는다.
-- 관심상품을 지우거나 회원이 탈퇴하면 함께 지워진다
CREATE TABLE notification_outbox (
    notification_outbox_id BIGINT      NOT NULL AUTO_INCREMENT,
    event_id               VARCHAR(36) NOT NULL COMMENT '알림 이벤트 번호(UUID). 다시 발행해도 같다',
    interest_product_id    BIGINT      NOT NULL,
    type                   ENUM ('REGISTRATION','STOCK_CHANGE','TARGET_PRICE') NOT NULL,
    availability           INT         NULL COMMENT '알릴 재고. 0: 없음, 1: 있음. 재고 알림만',
    created_at             DATETIME(6) NOT NULL,
    PRIMARY KEY (notification_outbox_id),
    CONSTRAINT uk_notification_outbox_interest_type UNIQUE (interest_product_id, type),
    CONSTRAINT fk_notification_outbox_interest FOREIGN KEY (interest_product_id) REFERENCES interest_products (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
