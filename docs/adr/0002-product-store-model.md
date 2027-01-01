# 0002. 제품은 모델 단위(product)와 판매처 단위(product_store)로 나눈다

- 상태: 채택
- 날짜: 2026-11-29
- 관련: 이슈 #1 (Step 3), PR #11

## 맥락
기존 `product`는 크롤러가 URL마다 한 줄씩 만드는 '판매처별 제품'이었고, 재고(`stock_status`)와 가격(`price`)이 1:1로 붙어 있었다. 그래서 같은 모델을 파는 판매처끼리 묶을 수 없고, 가격은 덮어써져 이력이 남지 않았다.

## 결정
- `product`: 판매처와 무관한 모델. `model_name`(UNIQUE)으로 판매처 제품을 묶는다.
- `product_store`: 판매처별 URL(UNIQUE)·재고·현재가·마지막 알림 상태. 기존 `stock_status` + `price`를 통합.
- `price_history`: 가격이 바뀔 때만 저장하고 30일이 지나면 삭제한다 (`PriceHistoryCleanupScheduler`). → 보관 기간은 1년으로 바뀜 (ADR 0013)
- 관심 제품과 알림은 `product_store` 단위다. API와 JS는 `productStoreId`를 쓴다.
- Step 5 전까지는 크롤러가 정규화한 제품명을 `model_name`으로 임시 사용한다 (실제 모델명 추출은 Step 5).

## 결과
- 같은 모델의 판매처별 가격 비교와 "재고 있는 판매처 중 최저가"를 쿼리 한 번으로 구할 수 있다.
- 지금은 제품명이 판매처마다 조금씩 다르면 다른 모델로 잡힌다. 실제로 묶이는 것은 Step 5 이후.
