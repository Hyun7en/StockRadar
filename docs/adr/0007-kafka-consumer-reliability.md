# 0007. 알림 Kafka 실패 처리: 컨테이너 재시도 + DLQ, 발행 실패는 호출한 쪽으로

- 상태: 채택 (토픽 구조와 재시도 예외 구분은 0009에서, 다시 받은 메시지의 처리는 0031에서, 발행 실패의 처리는 0032에서 일부 변경)
- 날짜: 2026-12-01
- 관련: #51, 이슈 #1 ⑧

## 맥락
알림 이벤트(`notification-events`)가 실패하면 흔적 없이 사라졌다.
- Consumer가 모든 예외를 잡아 로그만 남겨서, 설정해 둔 재시도와 DLQ가 한 번도 동작하지 않았다.
- JSON이 깨진 메시지는 역직렬화 단계에서 실패해 같은 메시지를 계속 다시 읽었다(poison pill).
- Producer의 `@Retryable`은 같은 클래스 안에서 호출해 프록시를 거치지 않아 적용되지 않았고, 발행 실패도 삼켰다. 재고 변경 알림은 발행이 실패해도 '알림 완료'(`last_notified_availability`)가 갱신돼 다시 보내지 않았다.

## 결정
- **Consumer**: 예외를 잡지 않고 컨테이너 에러 핸들러(`DefaultErrorHandler`)에 넘긴다. 1초 간격 3회 재시도 후 `dlq-notification-events`로 보낸다. DLQ로 보낼 때 ERROR 로그를 남긴다.
- **재시도하지 않는 예외**: 역직렬화 실패(`ErrorHandlingDeserializer`가 `DeserializationException`으로 바꿈)와 `BusinessException`은 다시 해도 결과가 같으므로 바로 DLQ로. 깨진 메시지는 원본 바이트 그대로 DLQ에 남긴다.
- **역직렬화 설정**: Consumer마다 다르므로 yml이 아니라 `KafkaConsumerConfig`에서 정한다.
- **Producer**: `@Retryable`(그리고 쓰는 곳이 없어진 spring-retry, aop 의존성)을 없애고 Kafka 클라이언트의 재전송(`delivery.timeout.ms` 안에서 자동 재시도, 멱등 Producer)에 맡긴다. 그래도 실패하면 예외를 던진다. 재고 변경 알림은 예외 때문에 상태가 갱신되지 않아 다음 스케줄러 주기(1분)에 다시 발행된다. → 2026-12-28부터 보낼 알림을 DB에 적어 두고 발행기가 다시 보낸다 (0032).
- **Manual Ack는 쓰지 않는다**: 로드맵에는 'Manual Ack 전환'으로 적었지만, 리스너가 동기로 처리하는 지금 구조에서는 이점이 없다. Spring Kafka 컨테이너는 `enable.auto.commit=false`로 동작하고, 오프셋은 리스너가 정상 반환했거나 에러 핸들러가 DLQ로 보낸 뒤에만 커밋한다. 이벤트 유실의 원인은 Ack 방식이 아니라 예외를 삼키던 코드였다.

## 결과
- Consumer 처리 실패는 재시도 후 DLQ에 남고, 깨진 메시지 하나가 Consumer를 막지 않는다.
- 재고 변경 알림 발행이 실패하면 다음 주기에 다시 보낸다. 같은 상품에 관심 회원이 여럿이면 앞서 성공한 회원은 알림을 한 번 더 받을 수 있다 (적어도 한 번 전달). → 0032에서 막았다.
- Kafka가 내려가 있으면 발행 한 건이 `delivery.timeout.ms`(기본 120초)까지 기다린다. 스케줄러는 실행 중 겹침을 막아 두어서 그동안 다음 주기를 건너뛴다.
- DLQ를 다시 처리하는 도구는 아직 없다. 필요하면 `kafka-console-consumer`로 내용과 `kafka_dlt-*` 헤더(원인 예외)를 확인한다.
- 남은 일: Consumer가 채널별 `BlockingQueue`(메모리)에 넣은 뒤 오프셋이 커밋되므로, 발송 전에 앱이 죽으면 큐에 있던 알림은 사라진다. 큐를 Kafka로 바꾸는 작업은 별도 이슈로 한다.
- `crawl-results`는 바꾸지 않았다: 저장 실패는 2회 재시도 후 로그만 남긴다 (다음 수집 주기에 같은 상품이 다시 들어온다).
