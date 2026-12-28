package org.example.stockradar.feature.product;

/**
 * 알릴 만한 재고 변화가 생겼다는 사실. 누구에게 어떻게 알릴지는 받는 쪽(notification)이 정한다 (#313).
 * 재고 상태를 바꾸는 트랜잭션 안에서 발행하므로, 받는 쪽이 예외를 던지면 재고 상태도 되돌아간다.
 *
 * @param availability 바뀐 재고. 0: 없음, 1: 있음
 */
public record StockChangedEvent(Long productStoreId, int availability) {
}
