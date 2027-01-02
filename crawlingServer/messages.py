# messages.py
"""
수집 결과 메시지 (토픽: crawl-results, 키: productUrl)
Spring Boot의 CrawlResultConsumer가 같은 형식을 읽는다. 필드를 바꾸면 양쪽을 같이 바꾼다.
재고를 모르는 제품(in_stock이 None)은 보내지 않는다 (#269).

{
  "store": "컴퓨존",
  "category": "GraphicsCard",
  "productName": "[MSI] 지포스 RTX 5060 Ti 벤투스 2X OC 플러스 D7 8GB",
  "productUrl": "https://www.compuzone.co.kr/product/product_detail.htm?ProductNo=1234579",
  "inStock": true,
  "price": 779000,                       # 품절이면 null (판매처가 가격을 보여 주지 않음)
  "crawledAt": "2026-11-30T14:40:08Z"    # UTC. 이력과 갱신 시각으로 저장하고, 10분보다 오래되면 알리지 않는다 (ADR 0018)
}

목록 메시지 (토픽: crawl-snapshots, 키: store). 모델 하나의 목록을 끝까지 읽었을 때만 보낸다.
Spring Boot의 CrawlSnapshotConsumer가 이 목록에 없는 제품을 "사라진 제품"으로 센다 (ADR 0014).
재고를 모르는 제품도 목록에는 있으므로 넣는다.

{
  "store": "컴퓨존",
  "model": "RTX 5060 Ti",                # targets.py의 이름 = TrackedModel.displayName
  "productUrls": ["https://www.compuzone.co.kr/product/product_detail.htm?ProductNo=1234579"]
}
"""
import json
from datetime import datetime, timezone

from aiokafka import AIOKafkaProducer

from config import KAFKA_BOOTSTRAP_SERVERS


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


def to_snapshot(items, store, model):
    return {"store": store, "model": model, "productUrls": [item.url for item in items]}


def serialize(message):
    return json.dumps(message, ensure_ascii=False).encode("utf-8")


def new_producer():
    """실제 크롤러(coroutine.py)와 예시 데이터(demo.py)가 함께 쓰는 Kafka producer"""
    return AIOKafkaProducer(
        bootstrap_servers=KAFKA_BOOTSTRAP_SERVERS,
        key_serializer=lambda key: key.encode("utf-8"),
        value_serializer=serialize,
        acks="all",
    )
