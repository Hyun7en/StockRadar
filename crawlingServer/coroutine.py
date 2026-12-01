# coroutine.py
"""
크롤러 실행기: 추적 모델(targets.py)별로 컴퓨존 그래픽카드 목록을 받아 DB에 저장한다. (1회 실행)
DB 직접 저장은 #29에서 Kafka 발행으로 바뀐다.
"""
import asyncio
import time
import aiomysql
import aiohttp
import logging
import os
from logging.handlers import TimedRotatingFileHandler
import compuzone
from targets import TRACKED_MODELS
from db_config import DB_CONFIG
import product_store_sql as sql

# 로그 디렉토리 생성
LOG_DIR = "logs"
if not os.path.exists(LOG_DIR):
    os.makedirs(LOG_DIR)

# 로그 설정 (터미널 + 파일 저장)
log_formatter = logging.Formatter("%(asctime)s [%(levelname)s] %(message)s", datefmt="%Y-%m-%d %H:%M:%S")
logger = logging.getLogger()
logger.setLevel(logging.INFO)

# 터미널 출력 핸들러
console_handler = logging.StreamHandler()
console_handler.setFormatter(log_formatter)
logger.addHandler(console_handler)

# 로그 파일 핸들러 (2일마다 자동 삭제)
file_handler = TimedRotatingFileHandler(os.path.join(LOG_DIR, "crawler.log"), when="D", interval=2, backupCount=1, encoding="utf-8")
file_handler.setFormatter(log_formatter)
logger.addHandler(file_handler)

# 비동기 DB 연결 및 적재 함수
async def save_to_db(pool, category_name, store_name, product_name, product_url, in_stock, price):
    """한 건 저장. price가 None(품절)이면 직전 가격을 유지한다."""
    async with pool.acquire() as conn:
        async with conn.cursor() as cursor:
            try:
                await conn.begin()

                # 1) category
                await cursor.execute(sql.SELECT_CATEGORY, (category_name,))
                row = await cursor.fetchone()
                if row:
                    category_id = row[0]
                else:
                    await cursor.execute(sql.INSERT_CATEGORY, (category_name,))
                    category_id = cursor.lastrowid

                # 2) store
                await cursor.execute(sql.SELECT_STORE, (store_name,))
                row = await cursor.fetchone()
                if row:
                    store_id = row[0]
                else:
                    await cursor.execute(sql.INSERT_STORE, (store_name,))
                    store_id = cursor.lastrowid

                # 3) product (모델 단위)
                model_name = sql.to_model_name(product_name)
                await cursor.execute(sql.SELECT_PRODUCT, (model_name,))
                row = await cursor.fetchone()
                if row:
                    product_id = row[0]
                else:
                    await cursor.execute(sql.INSERT_PRODUCT, (product_name, model_name, category_id))
                    product_id = cursor.lastrowid

                # 4) product_store (판매처별 재고·현재가)
                availability = 1 if in_stock else 0
                price_int = int(price) if price is not None else None
                await cursor.execute(sql.SELECT_PRODUCT_STORE, (product_url,))
                row = await cursor.fetchone()
                if row:
                    product_store_id, previous_price = row
                    await cursor.execute(sql.UPDATE_PRODUCT_STORE,
                                         (product_id, store_id, availability, price_int, product_store_id))
                else:
                    await cursor.execute(sql.INSERT_PRODUCT_STORE,
                                         (product_id, store_id, product_url, availability, price_int))
                    product_store_id, previous_price = cursor.lastrowid, None

                # 5) price_history (가격을 알고, 바뀐 경우에만)
                if sql.should_record_price(previous_price, price_int):
                    await cursor.execute(sql.INSERT_PRICE_HISTORY, (product_store_id, price_int))

                await conn.commit()
            except Exception as e:
                await conn.rollback()
                logger.error(f"DB 저장 중 오류 발생: {e}")

async def main():
    logger.info("MySQL 연결 풀 생성 중...")
    pool = await aiomysql.create_pool(
        host=DB_CONFIG["host"],
        port=DB_CONFIG["port"],
        user=DB_CONFIG["user"],
        password=DB_CONFIG["password"],
        db=DB_CONFIG["database"],
        autocommit=True,
        minsize=1,
        maxsize=5
    )

    start_time = time.perf_counter()
    saved = failed = 0
    timeout = aiohttp.ClientTimeout(total=30)
    async with aiohttp.ClientSession(timeout=timeout) as session:
        logger.info("컴퓨존 수집 시작: %s", ", ".join(TRACKED_MODELS))
        # 모델을 하나씩 순서대로 처리한다 (동시 요청으로 판매처에 부담을 주지 않도록)
        for index, model in enumerate(TRACKED_MODELS):
            if index > 0:
                await asyncio.sleep(compuzone.REQUEST_INTERVAL_SECONDS)
            try:
                items = await compuzone.collect_model(session, model)
            except Exception as e:
                failed += 1
                logger.error("'%s' 수집 실패: %s", model, e)
                continue
            in_stock = sum(1 for item in items if item.in_stock)
            logger.info("'%s' %d건 (재고 있음 %d, 품절 %d)", model, len(items), in_stock, len(items) - in_stock)
            for item in items:
                await save_to_db(pool, compuzone.CATEGORY_NAME, compuzone.STORE_NAME,
                                 item.name, item.url, item.in_stock, item.price)
                saved += 1

    pool.close()
    await pool.wait_closed()
    logger.info("수집 종료: 저장 %d건, 실패한 모델 %d개, %.1f초", saved, failed, time.perf_counter() - start_time)


if __name__ == '__main__':
    asyncio.run(main())
