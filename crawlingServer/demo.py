# demo.py
"""
공개 서버에서 실제 크롤러(coroutine.py) 대신 돌리는 예시 데이터 (ADR 0020).
판매처에 접속하지 않고, 만들어 낸 상품의 재고와 가격을 크롤러와 같은 형식으로 Kafka에 보낸다.
저장, 재고 변화 감지, 알림은 Spring Boot가 실제 수집 결과와 똑같이 처리한다.

재고와 가격은 상품과 시각만으로 정해진다. 따로 저장하는 것이 없어 다시 켜도 값이 이어진다.
"""
import asyncio
import logging
import os
import random
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from typing import Optional

import aiohttp
from aiokafka import AIOKafkaProducer

import messages
from config import CRAWL_RESULTS_TOPIC, KAFKA_BOOTSTRAP_SERVERS
from targets import TRACKED_MODELS

SITE_URL = os.getenv("DEMO_SITE_URL", "http://localhost:5173")  # 상품 링크는 우리 사이트의 설명으로 연결한다
API_URL = os.getenv("DEMO_API_URL", "http://localhost:8099")

CATEGORY_NAME = "GraphicsCard"
STORES = {"a": "예시몰 A", "b": "예시몰 B"}
BASE_PRICES = {"RTX 3050": 250_000, "RTX 5060": 450_000, "RTX 5060 Ti": 650_000, "RTX 5070": 900_000}
VARIANTS = ["듀얼팬", "트리플팬", "화이트"]

SEND_INTERVAL_SECONDS = 60
FAST_STOCK_MINUTES = 5
STOCK_MINUTES = 24 * 60
PRICE_MINUTES = 4 * 24 * 60
HISTORY_DAYS = 90

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class Listing:
    code: str
    store: str
    name: str
    base_price: int
    offset: int  # 모든 상품이 한꺼번에 바뀌지 않도록 바뀌는 시각을 어긋나게 한다 (분)
    fast: bool = False  # 재고 알림을 바로 확인할 수 있는 상품. 코드가 -fast로 끝나야 앱이 재입고 알림을 한 번 보낸 뒤 관심 등록을 해제한다 (DemoCleanupScheduler)

    @property
    def url(self) -> str:
        return f"{SITE_URL}/about?item={self.code}"


@dataclass(frozen=True)
class Item:
    name: str
    url: str
    in_stock: bool
    price: Optional[int]


def _listings():
    result = []
    for model in TRACKED_MODELS:
        slug = model.replace(" ", "").lower()
        base = BASE_PRICES[model]
        result.append(Listing(f"{slug}-fast", STORES["a"], f"[예시] 지포스 {model} 알림 체험용 ({FAST_STOCK_MINUTES}분마다 재고 변경)",
                              base, len(result) * 137, fast=True))
        for number, variant in enumerate(VARIANTS):
            for key, store in STORES.items():
                result.append(Listing(f"{slug}-{number}-{key}", store, f"[예시] 지포스 {model} {variant}",
                                      base + number * 30_000, len(result) * 137))
    return result


LISTINGS = _listings()


def state(listing: Listing, when: datetime) -> Item:
    minutes = int(when.timestamp() // 60) + listing.offset
    if listing.fast:
        in_stock = minutes // FAST_STOCK_MINUTES % 2 == 0
    else:
        in_stock = random.Random(f"{listing.code}:stock:{minutes // STOCK_MINUTES}").random() > 0.3
    rate = random.Random(f"{listing.code}:price:{minutes // PRICE_MINUTES}").uniform(0.93, 1.07)
    price = round(listing.base_price * rate / 1000) * 1000
    return Item(listing.name, listing.url, in_stock, price if in_stock else None)


def history(listing: Listing, now: datetime):
    """지난 90일 동안 바뀐 시점의 (상태, 시각). 오래된 것부터"""
    previous = None
    for hours in range(HISTORY_DAYS * 24, -1, -1):
        when = now - timedelta(hours=hours)
        item = state(listing, when)
        if item != previous:
            yield item, when
            previous = item


async def send(producer, listing, item, when):
    message = messages.to_message(item, listing.store, CATEGORY_NAME, when)
    await producer.send_and_wait(CRAWL_RESULTS_TOPIC, value=message, key=listing.url)


async def saved_urls(session) -> set:
    """앱이 저장한 상품의 주소. 앱이 아직 뜨는 중이면 빈 값"""
    urls = set()
    try:
        for model in TRACKED_MODELS:
            params = {"model": model.replace(" ", "").lower()}
            async with session.get(f"{API_URL}/api/v1/products", params=params) as response:
                response.raise_for_status()
                urls |= {item["product"]["productUrl"] for item in (await response.json())["data"]}
    except (aiohttp.ClientError, asyncio.TimeoutError) as e:
        logger.info("앱을 기다리는 중: %s", type(e).__name__)
        return set()
    return urls


async def fill_history(producer):
    """처음 켰을 때만 지난 이력을 보낸다. 이미 저장된 상품이 있으면 두 번 쌓이므로 보내지 않는다"""
    fast = [listing for listing in LISTINGS if listing.fast]
    regular = [listing for listing in LISTINGS if not listing.fast]
    async with aiohttp.ClientSession(timeout=aiohttp.ClientTimeout(total=10)) as session:
        # 앱이 토픽을 받기 시작하기 전에 보낸 메시지는 사라진다. 이력이 없는 상품으로 저장되는 것부터 확인한다
        while not {listing.url for listing in fast} <= (saved := await saved_urls(session)):
            now = datetime.now(timezone.utc)
            for listing in fast:
                await send(producer, listing, state(listing, now), now)
            await asyncio.sleep(5)
    if any(listing.url in saved for listing in regular):
        return
    now = datetime.now(timezone.utc)
    sent = 0
    for listing in regular:
        for item, when in history(listing, now):
            await send(producer, listing, item, when)
            sent += 1
    logger.info("지난 %d일 이력 %d건 전송", HISTORY_DAYS, sent)


async def main():
    producer = AIOKafkaProducer(
        bootstrap_servers=KAFKA_BOOTSTRAP_SERVERS,
        key_serializer=lambda key: key.encode("utf-8"),
        value_serializer=messages.serialize,
        acks="all",
    )
    await producer.start()
    try:
        await fill_history(producer)
        logger.info("예시 상품 %d개를 %d초마다 전송", len(LISTINGS), SEND_INTERVAL_SECONDS)
        while True:
            now = datetime.now(timezone.utc)
            for listing in LISTINGS:
                await send(producer, listing, state(listing, now), now)
            await asyncio.sleep(SEND_INTERVAL_SECONDS)
    finally:
        await producer.stop()


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
    asyncio.run(main())
