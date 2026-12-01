# messages.py
"""
수집 결과 메시지 (토픽: crawl-results, 키: productUrl)
Spring Boot의 CrawlResultConsumer가 같은 형식을 읽는다. 필드를 바꾸면 양쪽을 같이 바꾼다.

{
  "store": "컴퓨존",
  "category": "GraphicsCard",
  "productName": "[MSI] 지포스 RTX 5060 Ti 벤투스 2X OC 플러스 D7 8GB",
  "productUrl": "https://www.compuzone.co.kr/product/product_detail.htm?ProductNo=1234579",
  "inStock": true,
  "price": 779000,                       # 품절이면 null (판매처가 가격을 보여 주지 않음)
  "crawledAt": "2026-11-30T14:40:08Z"
}
"""
import json
from datetime import datetime, timezone


def to_message(item, store, category, crawled_at=None):
    crawled_at = crawled_at or datetime.now(timezone.utc)
    return {
        "store": store,
        "category": category,
        "productName": item.name,
        "productUrl": item.url,
        "inStock": item.in_stock,
        "price": item.price,
        "crawledAt": crawled_at.strftime("%Y-%m-%dT%H:%M:%SZ"),
    }


def serialize(message):
    return json.dumps(message, ensure_ascii=False).encode("utf-8")
