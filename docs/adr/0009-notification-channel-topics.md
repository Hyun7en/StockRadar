# 0009. 알림 발송을 채널별 Kafka 토픽으로: 메모리 큐 제거

- 상태: 채택 (발송 이력을 남기는 시점과 중복 발송은 0031에서 변경)
- 날짜: 2026-12-01
- 관련: #53, ADR 0007, 이슈 #1 ⑧

## 맥락
ADR 0007 이후에도 알림 흐름은 `notification-events` → Consumer(디스패처) → 채널별 메모리 큐(`BlockingQueue`, 채널마다 워커 5개) → 발송이었다.
- Consumer는 큐에 넣자마자 끝나서 오프셋이 커밋된다. 발송 전에 앱이 죽으면 큐에 있던 알림이 사라진다.
- 발송 실패는 큐 워커 안에서 FAILED로만 남고 재시도·DLQ가 없었다.
- Discord 발송은 JDA 콜백(비동기)이라 결과를 기다리지 않았다.

## 결정
- **채널별 토픽**: Producer(`KafkaNotificationProducer`)가 이벤트의 채널마다 `notification-email` / `notification-sms` / `notification-discord`에 바로 발행한다. `notification-events`, 디스패처, 큐 서비스 3개, 빈 구현이던 `WebPushService`를 없앤다 (WEB_PUSH 채널은 발송 수단이 생길 때까지 건너뛴다).
  - 토픽을 채널마다 나눠서 한 채널의 장애·재시도가 다른 채널 발송을 막지 않는다.
  - 고르지 않은 대안: `notification-events`를 두고 디스패처가 채널 토픽으로 다시 나누는 방식. 단계만 하나 늘고 얻는 것이 없다.
- **발송(`NotificationDeliveryService`)**: 채널별 Consumer가 받아 한 건씩 보낸다. Kafka 메시지에는 연락처가 없으므로(개인정보) memberId로 회원을 조회해 채운다.
  - 수신자 정보가 없으면 FAILED만 남기고 끝낸다.
  - 성공하면 SENT. 실패하면 예외를 던진다(메일·SMS는 `BusinessException(NOTIFICATION_SEND_FAILED)`, Discord는 JDA 예외).
  - Discord는 `complete()`로 결과를 기다린다 (Consumer 스레드에서 동기 발송).
- **실패 처리**: 1초 간격 3회 재시도 후 FAILED를 한 번 남기고 `dlq-<토픽>`(예: `dlq-notification-email`)으로 보낸다. 재시도 중간에는 이력을 남기지 않는다.
- **재시도 구분 변경 (ADR 0007 수정)**: `BusinessException` 전체가 아니라 HTTP 4xx 계열(데이터 문제, 예: 회원 없음)만 재시도하지 않는다. 5xx 계열(외부 발송 실패 `NOTIFICATION_SEND_FAILED` 502 등)은 재시도한다. 역직렬화 실패는 그대로 바로 DLQ.

## 결과
- 발송이 끝나기 전에는 오프셋이 커밋되지 않으므로, 앱이 죽어도 재시작 후 다시 보낸다 (적어도 한 번 전달: 발송 직후 죽으면 한 번 더 갈 수 있다).
- notification_log에는 채널마다 최종 결과 한 줄만 남는다 (SENT, 수신자 없음 FAILED, 재시도 후 FAILED).
- 동시 발송이 채널마다 워커 5개에서 Consumer 1개(파티션 1개)로 줄었다. 지금 알림 양에서는 충분하고, 늘어나면 토픽 파티션과 리스너 concurrency를 같이 올린다.
- 외부 서비스가 계속 실패하면 한 건마다 재시도 3초가 들고 그동안 같은 채널의 다음 알림이 기다린다.
- 배포 시: 옛 `notification-events`에 남은 메시지는 읽는 Consumer가 없다. 배포 전에 비어 있는지 확인한다 (지금은 운영 배포가 없어 해당 없음).
