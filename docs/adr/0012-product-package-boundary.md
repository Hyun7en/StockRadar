# 0012. 제품 도메인은 product 패키지에, crawl은 수집 결과 입구만

- 상태: 채택 (재고 변화 1분 주기 감지는 0015에서, 양방향 의존은 0032에서 변경)
- 날짜: 2026-12-18
- 관련: #103, 이슈 #1 3-2(백엔드 패키지 구조), ADR 0002

## 맥락
제품 엔티티(Product, ProductStore, PriceHistory, Store, Category)와 레포지토리, 재고 변화 감지(`StockChangeService`·`StockChangeScheduler`), 가격 이력 정리 스케줄러가 `feature/crawl`에 있었다. Step 5에서 크롤러를 Kafka로 바꿀 때 수집 코드와 함께 자리 잡은 결과다.
- 제품 API(`feature/product`)와 알림(`feature/notification`)이 제품을 쓰려면 "크롤러 패키지"를 참조해야 했다.
- 제품 코드를 찾는 사람이 `product`를 열면 API만 있고 데이터는 없었다.

## 결정
- **`feature/product`**: 제품 도메인 전체. 엔티티·레포지토리, 조회(`ProductQueryService`), 재고 변화 감지(`StockChangeService`), 스케줄러(재고 변화 1분 주기, 가격 이력 30일 정리), API, `TrackedModel`.
- **`feature/crawl`**: 크롤러가 Kafka로 보낸 결과를 받아 저장하는 입구만. `CrawlResultConsumer`, `CrawlResultMessage`, `CrawlIngestService`. 저장은 `product`의 레포지토리를 쓴다.
- 재고 변화 감지는 "수집"이 아니라 "저장된 제품 상태 비교 → 관심 회원 알림"이라 `product`에 둔다. 수집(`CrawlIngestService`)과 감지는 이미 분리돼 있다(#48).
- 고르지 않은 대안: 이슈 #1 3-2의 `domain/` · `api/` · `infrastructure/` 계층 분리. 모든 기능 패키지를 옮겨야 해서 변경이 크고, 지금 `feature/<기능>/<계층>` 구조로도 경계가 충분히 드러난다.

## 결과
- 동작·API·DB는 그대로다. 테이블 이름은 엔티티의 `@Table`로 고정돼 있어 Flyway·`ddl-auto: validate`에 영향이 없고, Kafka 역직렬화 허용 패키지(`notification.dto`)도 바뀌지 않는다.
- 의존 방향이 `crawl → product`, `notification → product`로 정리된다. `product`가 `crawl`을 참조하지 않게 유지한다.
- 감수하는 것: `StockChangeService`는 관심 회원을 찾고 알림을 보내려고 `notification`을 참조하므로 `product ↔ notification`은 양방향이다. 감지 결과를 이벤트로 발행하고 `notification`이 받게 하면 끊을 수 있지만, 지금은 이동만 하고 동작은 바꾸지 않는다. → 2026-12-28에 이벤트로 바꿔 `notification → product` 한 방향이 됐다 (0032).
- 새 판매처나 수집 방식이 생기면 `crawl`에, 제품 데이터·조회·감지 규칙은 `product`에 둔다.
