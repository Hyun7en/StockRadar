# ERD

Flyway 마이그레이션 V28까지 적용한 상태의 테이블 관계입니다. 정확한 컬럼과 제약은 `src/main/resources/db/migration`이 기준이고, 테이블을 바꾸는 PR에서 이 문서도 함께 고칩니다.

## 전체 관계

```mermaid
erDiagram
    category |o--o{ product : "분류"
    product ||--o{ product_store : "판매처별 제품"
    store ||--o{ product_store : "판매처"
    product_store ||--o{ price_history : "가격 변화"
    product_store ||--o{ stock_history : "재고 변화"

    member ||--o{ interest_products : "관심 제품"
    product_store ||--o{ interest_products : "관심 대상"
    member |o--o{ notification_settings : "채널별 설정"
    interest_products ||--o{ notification_outbox : "보낼 알림"
    member ||--o{ notification_log : "받은 알림"
    product_store ||--o{ notification_log : "알림 대상"

    member |o--o{ board : "작성 (비회원, 탈퇴는 NULL)"
    member ||--o{ nickname_hold : "바꾸기 전 닉네임"
    board |o--o| board_content : "본문"
    board |o--o{ comments : "댓글"
    comments |o--o{ comments : "답글"
    board ||--o{ board_like : "추천"
    member ||--o{ board_like : "추천한 글"
    board |o--o{ board_image : "사진"
    member |o--o{ board_image : "올린 사진 (탈퇴는 NULL)"
    board |o--o{ report : "글 신고"
    comments |o--o{ report : "댓글 신고"
    member |o--o{ report : "신고 (비회원, 탈퇴는 NULL)"
    member |o--o{ comments : "작성 (비회원, 탈퇴는 NULL)"

    member |o--o{ customer_inquiry : "문의"
    customer_inquiry |o--o| inquiry_processing : "답변"

    news
    admin_access_log
```

## 제품과 알림

```mermaid
erDiagram
    category {
        bigint category_id PK
        varchar category_name UK
    }
    store {
        int store_id PK
        varchar store_name UK
    }
    product {
        bigint product_id PK
        bigint category_id FK
        varchar product_name
        varchar model_name UK
    }
    product_store {
        bigint product_store_id PK
        bigint product_id FK
        int store_id FK
        varchar product_url UK
        int availability "0 품절, 1 재고 있음"
        bigint current_price
        datetime last_updated
        int last_notified_availability "마지막 알림 때의 재고"
        datetime last_notified_at
        int missing_count "목록에서 연속으로 안 보인 횟수"
    }
    price_history {
        bigint price_history_id PK
        bigint product_store_id FK
        bigint price
        datetime recorded_at
    }
    stock_history {
        bigint stock_history_id PK
        bigint product_store_id FK
        int availability
        datetime recorded_at
    }
    interest_products {
        bigint id PK
        bigint member_code FK "product_store_id와 함께 유일"
        bigint product_store_id FK
        bigint target_price "NULL이면 목표가 알림 끔"
        datetime target_notified_at
        datetime created_at
    }
    notification_outbox {
        bigint notification_outbox_id PK
        varchar event_id "다시 발행해도 같은 번호"
        bigint interest_product_id FK "type과 함께 유일"
        enum type "REGISTRATION, STOCK_CHANGE, TARGET_PRICE"
        int availability "알릴 재고. 재고 알림만"
        datetime created_at
    }
    notification_settings {
        bigint id PK
        bigint member_code FK "channel과 함께 유일"
        enum channel "DISCORD, EMAIL, SMS, WEB_PUSH"
        bit enabled
    }
    notification_log {
        bigint notification_log_id PK
        varchar event_id "channel과 함께 유일. 전 이력은 NULL"
        bigint member_code FK
        bigint product_store_id FK
        enum type "REGISTRATION, STOCK_CHANGE, TARGET_PRICE, RESTOCK_AT_TARGET"
        enum channel
        enum status "SENT, FAILED, PENDING"
        varchar error_message
        datetime created_at
    }
    category |o--o{ product : ""
    product ||--o{ product_store : ""
    store ||--o{ product_store : ""
    product_store ||--o{ price_history : ""
    product_store ||--o{ stock_history : ""
    product_store ||--o{ interest_products : ""
    interest_products ||--o{ notification_outbox : ""
    product_store ||--o{ notification_log : ""
```

- 같은 모델도 판매처마다 가격과 재고가 달라 `product`와 `product_store`로 나눴습니다. 관심 제품과 알림은 `product_store` 단위입니다. ([ADR 0002](adr/0002-product-store-model.md))
- `price_history`와 `stock_history`는 값이 바뀔 때만 기록하고 1년 보관합니다. ([ADR 0013](adr/0013-price-stock-history-retention.md))
- `notification_outbox`에는 아직 발행하지 않은 알림만 있습니다. 재고 상태와 함께 저장하고, 발행하면 지웁니다. 관심 제품을 지우면 함께 지워집니다. ([ADR 0032](adr/0032-notification-outbox.md))
- `notification_log`에는 발송 결과를 남깁니다. `event_id`와 `channel`로 같은 알림을 두 번 보내지 않게 합니다. ([ADR 0004](adr/0004-notification-log.md), [ADR 0031](adr/0031-notification-event-id.md))

## 회원, 커뮤니티, 문의

```mermaid
erDiagram
    member {
        bigint member_code PK
        varchar member_id UK "로그인 이메일"
        varchar member_pw
        varchar nickname UK
        datetime nickname_changed_at "바꾼 적이 없으면 NULL"
        varchar member_phone
        boolean confirm_writes "고칠 때도 비밀번호 확인"
        varchar discord_user_id UK
        varchar google_id UK
        enum role "ADMIN, MEMBER"
        datetime created_at
        datetime last_modified_at
    }
    nickname_hold {
        varchar nickname PK "바꾸기 전 닉네임"
        bigint member_code FK "예전 주인"
        datetime held_until "바꾼 지 30일 뒤"
    }
    withdrawn_account {
        char key_hash PK "탈퇴한 이메일이나 소셜 계정을 서버 키로 바꾼 값"
        date blocked_until "탈퇴한 지 30일 뒤"
    }
    board {
        bigint board_id PK
        bigint member_code FK "비회원, 탈퇴는 NULL"
        varchar board_title
        enum category "RESTOCK, QUESTION, REVIEW, FREE"
        varchar model "모델 slug (rtx5070). 고르지 않으면 NULL"
        bigint view_count
        bigint comment_count
        bigint like_count "board_like의 줄 수와 같다"
        varchar guest_nickname "있으면 비회원 글"
        varchar guest_password "BCrypt"
        varchar guest_ip "3개월 뒤 지움"
        datetime created_at
        datetime updated_at
        datetime deleted_at "있으면 지운 글"
        boolean deleted_by_admin "관리자가 지웠으면 1. 이것만 되살린다"
    }
    board_content {
        bigint content_id PK
        bigint board_id FK, UK
        text content
    }
    comments {
        bigint comment_id PK
        bigint board_id FK
        bigint member_id FK "member.member_code"
        bigint parent_id FK "답글이면 부모 댓글. 한 단계만"
        varchar content
        varchar guest_nickname
        varchar guest_password "BCrypt"
        varchar guest_ip "3개월 뒤 지움"
        datetime created_at
        datetime updated_at "쓴 사람이 고친 때. 고친 적이 없으면 NULL"
        datetime deleted_at
        boolean deleted_by_admin
    }
    board_like {
        bigint board_id PK, FK
        bigint member_code PK, FK
        datetime created_at
    }
    board_image {
        char image_id PK "UUID. 파일 이름과 주소"
        bigint member_code FK "올린 회원. 탈퇴는 NULL"
        bigint board_id FK "NULL이면 붙지 않은 사진"
        int display_order "글 안에서의 순서"
        int width
        int height
        bigint size_bytes
        datetime unattached_at "올린 때나 글에서 뗀 때"
    }
    report {
        bigint report_id PK
        bigint board_id FK "글이나 댓글 중 하나만. member_code와 함께 유일"
        bigint comment_id FK "member_code와 함께 유일"
        bigint member_code FK "비회원, 탈퇴는 NULL"
        enum reason "SPAM, ABUSE, PRIVACY, COPYRIGHT, ILLEGAL, OTHER"
        varchar detail
        varchar email "결과를 받을 주소. 처리하면 지움"
        datetime created_at
        datetime resolved_at "NULL이면 처리하지 않은 신고"
        enum result "DELETED, KEPT"
    }
    customer_inquiry {
        bigint inquiry_id PK
        bigint member_id FK "member.member_code"
        varchar inquiry_title
        varchar inquiry_content
        int inquiry_category "1 알림, 2 제품과 가격, 3 계정, 4 커뮤니티, 5 기타"
        int inquiry_status
        varchar inquiry_url "쓰지 않음"
        datetime created_at
        datetime updated_at "고친 때. 고친 적이 없으면 NULL"
    }
    inquiry_processing {
        bigint processing_id PK
        bigint inquiry_id FK, UK
        varchar processing_title "#342부터 쓰지 않음"
        varchar processing_content
        datetime finish_time
        enum mail_status "SENDING, SENT, FAILED. 전에 보낸 답변은 NULL"
        datetime mail_requested_at "메일을 보내기 시작한 때"
        datetime updated_at "답변을 고친 때. 고친 적이 없으면 NULL"
        boolean unread "문의한 사람이 아직 열어 보지 않은 답변"
    }
    member ||--o{ nickname_hold : ""
    member |o--o{ board : ""
    board |o--o| board_content : ""
    board |o--o{ comments : ""
    comments |o--o{ comments : ""
    board ||--o{ board_like : ""
    member ||--o{ board_like : ""
    board |o--o{ board_image : ""
    member |o--o{ board_image : ""
    board |o--o{ report : ""
    comments |o--o{ report : ""
    member |o--o{ report : ""
    member |o--o{ comments : ""
    member |o--o{ customer_inquiry : ""
    customer_inquiry |o--o| inquiry_processing : ""
```

- 글과 댓글은 지우면 `deleted_at`만 찍고, 지운 지 3개월이 지난 글은 본문, 댓글, 추천, 신고와 함께 완전히 지웁니다. 사진은 글에서 떨어지고, 붙지 않은 지 하루가 지난 사진과 함께 지웁니다. ([ADR 0029](adr/0029-post-images.md))
- 회원이 탈퇴하면 글과 댓글은 작성자 없이 남기고, 문의, 관심 제품, 추천, 알림 설정과 이력은 지웁니다. 신고는 남기고 회원과 이메일만 비웁니다. 글에 붙은 사진은 올린 회원만 비웁니다. ([ADR 0017](adr/0017-member-withdrawal.md))
- `nickname_hold`에는 바꾸기 전 닉네임이 있고, `held_until`까지 다른 사람이 쓸 수 없습니다. 지난 줄은 매일 지우고, 탈퇴하면 함께 지워집니다. ([ADR 0022](adr/0022-nickname.md))
- `withdrawn_account`에는 탈퇴한 이메일과 소셜 계정을 알아보는 값만 있고, 다른 표와 이어지지 않습니다. `blocked_until`부터 다시 가입할 수 있고, 지난 줄은 매일 지웁니다. ([ADR 0017](adr/0017-member-withdrawal.md))
- 비회원 글은 `guest_*` 컬럼을 씁니다. ([ADR 0023](adr/0023-guest-posts.md))
- 관리자가 지운 글과 댓글은 `deleted_by_admin`이 1이고, 되살리면 `deleted_at`과 함께 비웁니다. 쓴 사람이 지운 것은 0이라 되살리지 않습니다. ([ADR 0027](adr/0027-reports.md))
- 신고는 글이나 댓글 하나를 가리킵니다. 처리하면 이메일을 지우고 결과만 남깁니다. ([ADR 0027](adr/0027-reports.md))

## 테크 뉴스

```mermaid
erDiagram
    news {
        bigint news_id PK
        varchar url UK "기사 주소. 대소문자를 구분"
        varchar title
        varchar source "매체 이름"
        enum category "NEWS, GUIDE, COMPARE, AI"
        varchar summary "직접 쓴 한 줄 소개"
        varchar model "관련 모델의 slug. 없으면 NULL"
        date published_on "기사가 나온 날짜"
        varchar points "볼 수 있는 것. 줄바꿈으로 나눈 세 줄까지"
        boolean featured "맨 위에 크게. 많아야 하나"
        datetime created_at "올린 때"
    }
```

- 다른 테이블과 이어지지 않습니다. 기사의 링크와 직접 쓴 소개만 저장합니다. ([ADR 0028](adr/0028-news-links-only.md))

## 관리자 접속기록

```mermaid
erDiagram
    admin_access_log {
        bigint admin_access_log_id PK
        bigint member_code "관리자의 회원 번호. 외래 키 아님"
        datetime accessed_at
        varchar ip
        varchar method
        varchar path "쿼리까지, 500자"
    }
```

- 관리자가 탈퇴해도 남도록 회원과 잇지 않습니다. 1년이 지나면 지웁니다. ([ADR 0030](adr/0030-admin-access-log.md))
