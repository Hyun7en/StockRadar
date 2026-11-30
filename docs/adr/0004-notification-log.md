# 0004. 알림 발송 이력은 notification_log 한 테이블에 남긴다

- 상태: 채택 (테이블만 존재, 기록 코드는 Step 6에서 추가)
- 날짜: 2026-11-29
- 관련: 이슈 #1 (Step 3, Step 6), PR #11

## 맥락
`notifications`, `member_notifications`, `notification_logs` 3개 테이블이 있었지만, 저장하는 코드는 없고 삭제하는 코드만 있었다. 발송 성공·실패를 확인할 방법이 없었다. 이슈 #1에서도 '통합'과 '제거 검토'로 내용이 엇갈렸다.

## 결정
- 3개를 `notification_log` 하나로 대체한다: 누구에게(member), 어떤 판매처 상품 건으로(product_store), 어떤 종류(REGISTRATION/STOCK_CHANGE), 어느 채널로, 결과(SENT/FAILED)와 오류 메시지.
- 관심상품을 삭제해도 이력이 남도록 `interest_products`가 아니라 `product_store`를 참조한다.
- 실제 기록은 Step 6(알림 서비스 분리, Kafka Consumer 신뢰성 개선) 때 추가한다.

## 결과
- 발송 실패 추적과 중복 발송 방지의 근거 데이터가 생긴다 (Step 6 이후).
- 그 전까지 엔티티(`NotificationLog`)는 쓰이지 않지만 의도적으로 남겨 둔다.
