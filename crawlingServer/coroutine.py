# coroutine.py
"""
크롤러 실행기: 판매처(컴퓨존, 아이코다)마다 추적 모델(targets.py)별 그래픽카드 목록을 받아 Kafka(crawl-results)로 보낸다. (1회 실행)
DB 저장과 재고 변화 감지는 Spring Boot가 맡는다 (#29).
"""
import asyncio
import logging
import time

import aiohttp
from aiokafka import AIOKafkaProducer

import compuzone
import icoda
import messages
from config import KAFKA_BOOTSTRAP_SERVERS, CRAWL_RESULTS_TOPIC, CRAWL_SNAPSHOTS_TOPIC
from targets import TRACKED_MODELS

STORES = [compuzone, icoda]  # 각 모듈: STORE_NAME, CATEGORY_NAME, collect_model

# 로그는 화면으로만 내보낸다. 컨테이너에서는 docker가 모으고 크기를 제한한다
logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s", datefmt="%Y-%m-%d %H:%M:%S")
logger = logging.getLogger(__name__)


async def main():
    producer = AIOKafkaProducer(
        bootstrap_servers=KAFKA_BOOTSTRAP_SERVERS,
        key_serializer=lambda key: key.encode("utf-8"),
        value_serializer=messages.serialize,
        acks="all",
    )
    await producer.start()

    start_time = time.perf_counter()
    sent = failed_models = 0
    try:
        timeout = aiohttp.ClientTimeout(total=30)
        async with aiohttp.ClientSession(timeout=timeout) as session:
            for store in STORES:
                logger.info("%s 수집 시작: %s", store.STORE_NAME, ", ".join(TRACKED_MODELS))
                # 모델을 하나씩 순서대로 처리한다 (동시 요청으로 판매처에 부담을 주지 않도록)
                for index, model in enumerate(TRACKED_MODELS):
                    if index > 0:
                        await asyncio.sleep(compuzone.REQUEST_INTERVAL_SECONDS)
                    try:
                        collected = await store.collect_model(session, model)
                    except Exception as e:
                        failed_models += 1
                        logger.error("%s '%s' 수집 실패: %s %s", store.STORE_NAME, model, type(e).__name__, e)
                        continue
                    items = collected.items
                    known = [item for item in items if item.in_stock is not None]
                    in_stock = sum(1 for item in known if item.in_stock)
                    logger.info("%s '%s' %d건 (재고 있음 %d, 품절 %d)", store.STORE_NAME, model, len(items), in_stock, len(known) - in_stock)
                    # 모르는 상품을 품절로 보내면 잘못된 품절 알림이 간다. 보내지 않으면 앱에서 직전 값이 남다가 "확인 안 됨"이 된다 (#269)
                    if len(known) < len(items):
                        logger.warning("%s '%s' 재고를 알 수 없는 상품 %d건은 보내지 않음: 페이지 구조가 바뀌었을 수 있음",
                                       store.STORE_NAME, model, len(items) - len(known))
                    for item in known:
                        message = messages.to_message(item, store.STORE_NAME, store.CATEGORY_NAME)
                        # 키를 상품 URL로 두어 같은 상품의 메시지가 순서대로 처리되게 한다
                        await producer.send_and_wait(CRAWL_RESULTS_TOPIC, value=message, key=item.url)
                        sent += 1
                    # 재고를 모르는 상품도 목록에는 있으므로 함께 넣는다.
                    # 일부만 읽은 목록을 보내면 못 읽은 상품이 사라진 것으로 보이므로, 끝까지 읽었을 때만 보낸다 (#150)
                    if collected.complete:
                        snapshot = messages.to_snapshot(items, store.STORE_NAME, model)
                        await producer.send_and_wait(CRAWL_SNAPSHOTS_TOPIC, value=snapshot, key=store.STORE_NAME)
                    else:
                        logger.warning("%s '%s' 목록을 끝까지 읽지 못해 사라진 상품 확인을 건너뜀", store.STORE_NAME, model)
    finally:
        await producer.stop()

    logger.info("수집 종료: Kafka 전송 %d건, 실패한 모델 %d개, %.1f초", sent, failed_models, time.perf_counter() - start_time)


if __name__ == '__main__':
    asyncio.run(main())
