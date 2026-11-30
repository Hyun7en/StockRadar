# coroutine.py
import asyncio
import time
import aiomysql
import aiohttp
import logging
import os
from logging.handlers import TimedRotatingFileHandler
from crawler2 import process_task
from url_config import URL_TASKS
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
    """한 건 저장 (SQL은 product_store_sql.py와 동기 크롤러가 공유)"""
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
                price_int = int(price)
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

                # 5) price_history (가격이 바뀐 경우에만)
                if previous_price != price_int:
                    await cursor.execute(sql.INSERT_PRICE_HISTORY, (product_store_id, price_int))

                await conn.commit()
            except Exception as e:
                await conn.rollback()
                logger.error(f"DB 저장 중 오류 발생: {e}")

async def main():
    # DB 커넥션 풀 생성 (aiomysql)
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

    async with aiohttp.ClientSession() as session:
        logger.info("크롤링 시작!")
        tasks = [process_task(session, task) for task in URL_TASKS]
        start_time = time.perf_counter()
        results = await asyncio.gather(*tasks, return_exceptions=True)
        end_time = time.perf_counter()
        elapsed_time = end_time - start_time

        total = len(results)
        success_count = sum(1 for res in results if not isinstance(res, Exception))
        fail_count = total - success_count

        logger.info(f"총 작업: {total} 건, 성공: {success_count} 건, 실패: {fail_count} 건, 크롤링 소요 시간: {elapsed_time:.2f} 초")

        # DB 저장: 각 URL_TASKS의 정보와 크롤링 결과를 매핑하여 저장
        for task, res in zip(URL_TASKS, results):
            if not isinstance(res, Exception):
                category_name = task["categoryName"]
                store_name = task["storeName"]
                product_url = task["url"]
                product_name = res[1]
                in_stock = res[2]
                price_value = res[3]
                await save_to_db(pool, category_name, store_name, product_name, product_url, in_stock, price_value)
    
    pool.close()
    await pool.wait_closed()
    logger.info("크롤링 종료!")

if __name__ == '__main__':
    asyncio.run(main())
