# 0004. 알림 발송 이력은 notification_log 한 테이블에 남긴다

- 상태: 채택 (2026-12-01 #45에서 기록 시작, 기록 시점과 `PENDING`은 0031에서 변경)
- 날짜: 2026-11-29
- 관련: 이슈 #1 (Step 3, Step 6), PR #11

## 맥락
`notifications`, `member_notifications`, `notification_logs` 3개 테이블이 있었지만, 저장하는 코드는 없고 삭제하는 코드만 있었다. 발송 성공·실패를 확인할 방법이 없었다. 이슈 #1에서도 '통합'과 '제거 검토'로 내용이 엇갈렸다.

## 결정
- 3개를 `notification_log` 하나로 대체한다: 누구에게(member), 어떤 판매처 제품 건으로(product_store), 어떤 종류(REGISTRATION/STOCK_CHANGE), 어느 채널로, 결과(SENT/FAILED)와 오류 메시지.
- 관심 제품을 삭제해도 이력이 남도록 `interest_products`가 아니라 `product_store`를 참조한다.
- 실제 기록은 Step 6(알림 서비스 분리, Kafka Consumer 신뢰성 개선) 때 추가한다.

## 결과
- 발송 실패 추적과 중복 발송 방지의 근거 데이터가 생긴다 (Step 6 이후).
- 기록 방식 (#45):
  - 채널(EMAIL / SMS / DISCORD)마다 한 줄. 이메일·SMS는 큐 워커가 전송 결과로, Discord는 JDA 콜백에서 기록한다.
  - 수신자 정보가 없어 건너뛴 채널도 `FAILED`("수신자 정보 없음: ...")로 남긴다.
  - 알림 이벤트에 `productStoreId`가 없으면(이전 형식의 Kafka 메시지) 기록하지 않고 경고 로그만 남긴다.
  - `PENDING`은 아직 쓰지 않는다 (큐에 넣는 시점 기록은 Kafka Consumer 신뢰성 작업에서 검토). → 2026-12-28부터 보내기 전에 `PENDING`을 남긴다 (ADR 0031).
