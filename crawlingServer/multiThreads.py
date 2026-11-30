import schedule
import time
import requests
import mysql.connector
import mysql.connector.pooling  # 커넥션 풀 사용
from concurrent.futures import ThreadPoolExecutor

from crawler import get_amazon_data, get_ssg_data, get_11st_data
from url_config import URL_TASKS
from db_config import DB_CONFIG
from product_store_sql import save_product_sync

# === 1) 커넥션 풀 생성 ===
dbconfig = DB_CONFIG  # 접속 정보는 환경변수/.env (db_config.py)

pool = mysql.connector.pooling.MySQLConnectionPool(
    pool_name="mypool",
    pool_size=5,
    pool_reset_session=True,
    **dbconfig
)

def save_to_db(category_name, store_name, product_name, product_url, in_stock, price):
    """
    커넥션 풀에서 conn을 하나 가져와서 DB 작업 후 반환.
    """
    conn = pool.get_connection()
    cursor = conn.cursor()

    try:
        save_product_sync(cursor, category_name, store_name, product_name, product_url, in_stock, price)
        conn.commit()
    except Exception as e:
        print(f"[ERROR] DB 저장 중 오류 발생: {e}")
        conn.rollback()
    finally:
        cursor.close()
        conn.close()


def crawl_one(task):
    """
    단일 URL 크롤링 + DB 저장 (스레드에서 병렬 실행)
    """
    category_name = task["categoryName"]
    store_name = task["storeName"]
    product_url = task["url"]

    with requests.Session() as session:
        if store_name == "Amazon":
            product_name, in_stock, price = get_amazon_data(product_url)  # Selenium 사용
        elif store_name == "SSG":
            product_name, in_stock, price = get_ssg_data(session, product_url)
        elif store_name == "11ST":
            product_name, in_stock, price = get_11st_data(session, product_url)
        else:
            product_name, in_stock, price = ("Unknown Product", False, 0)

    print(f"[{store_name}] 크롤링 -> {product_name}, 재고: {in_stock}, 가격: {price}")
    save_to_db(category_name, store_name, product_name, product_url, in_stock, price)

    return (product_url, product_name, in_stock, price)

def job():
    """
    멀티스레드 크롤링 작업 실행
    """
    print("\n=== job() 함수 실행 (멀티스레드 + 커넥션 풀) ===")
    start_time = time.perf_counter()

    max_workers = 5
    with ThreadPoolExecutor(max_workers=max_workers) as executor:
        results = list(executor.map(crawl_one, URL_TASKS))

    end_time = time.perf_counter()
    elapsed = end_time - start_time
    print(f"=== 모든 URL 크롤링 및 DB 저장 완료! 총 {len(results)}건, 소요 시간: {elapsed:.2f}초 ===")

if __name__ == "__main__":
    print("Requests + BeautifulSoup + Selenium 크롤링 서버 시작!")
    job()
    schedule.every(5).minutes.do(job)

    while True:
        schedule.run_pending()
        time.sleep(1)
