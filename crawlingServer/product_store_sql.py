# product_store_sql.py
"""
크롤링 결과 저장 SQL (이슈 #1 Step 3 스키마: product 1 ─ N product_store 1 ─ N price_history)

- product      : 판매처와 무관한 상품(모델). model_name으로 찾는다.
                 Step 5에서 모델명 추출 로직이 생기기 전까지는 정규화한 상품명을 model_name으로 쓴다.
- product_store: 판매처별 URL·재고·현재가. product_url로 찾는다.
- price_history: 가격이 바뀌었을 때(또는 처음 저장할 때)만 한 줄 추가한다.

동기 크롤러(singleThread.py, multiThreads.py)는 save_product_sync()를 쓰고,
비동기 크롤러(coroutine.py)는 같은 SQL 상수를 await로 실행한다.
"""

SELECT_CATEGORY = "SELECT category_id FROM category WHERE category_name = %s"
INSERT_CATEGORY = "INSERT INTO category (category_name) VALUES (%s)"

SELECT_STORE = "SELECT store_id FROM store WHERE store_name = %s"
INSERT_STORE = "INSERT INTO store (store_name) VALUES (%s)"

SELECT_PRODUCT = "SELECT product_id FROM product WHERE model_name = %s"
INSERT_PRODUCT = "INSERT INTO product (product_name, model_name, category_id) VALUES (%s, %s, %s)"

SELECT_PRODUCT_STORE = "SELECT product_store_id, current_price FROM product_store WHERE product_url = %s"
UPDATE_PRODUCT_STORE = """
    UPDATE product_store
    SET product_id = %s, store_id = %s, availability = %s, current_price = %s, last_updated = NOW()
    WHERE product_store_id = %s
"""
INSERT_PRODUCT_STORE = """
    INSERT INTO product_store (product_id, store_id, product_url, availability, current_price, last_updated)
    VALUES (%s, %s, %s, %s, %s, NOW())
"""

INSERT_PRICE_HISTORY = "INSERT INTO price_history (product_store_id, price, recorded_at) VALUES (%s, %s, NOW())"


def to_model_name(product_name):
    """임시 모델명: 공백을 정리한 상품명 (VARCHAR(255))"""
    return " ".join(product_name.split())[:255]


def save_product_sync(cursor, category_name, store_name, product_name, product_url, in_stock, price):
    """DB-API 커서(mysql.connector)로 한 건 저장. 커밋/롤백은 호출하는 쪽에서 한다."""
    cursor.execute(SELECT_CATEGORY, (category_name,))
    row = cursor.fetchone()
    if row:
        category_id = row[0]
    else:
        cursor.execute(INSERT_CATEGORY, (category_name,))
        category_id = cursor.lastrowid

    cursor.execute(SELECT_STORE, (store_name,))
    row = cursor.fetchone()
    if row:
        store_id = row[0]
    else:
        cursor.execute(INSERT_STORE, (store_name,))
        store_id = cursor.lastrowid

    model_name = to_model_name(product_name)
    cursor.execute(SELECT_PRODUCT, (model_name,))
    row = cursor.fetchone()
    if row:
        product_id = row[0]
    else:
        cursor.execute(INSERT_PRODUCT, (product_name, model_name, category_id))
        product_id = cursor.lastrowid

    availability = 1 if in_stock else 0
    price_int = int(price)
    cursor.execute(SELECT_PRODUCT_STORE, (product_url,))
    row = cursor.fetchone()
    if row:
        product_store_id, previous_price = row
        cursor.execute(UPDATE_PRODUCT_STORE, (product_id, store_id, availability, price_int, product_store_id))
    else:
        cursor.execute(INSERT_PRODUCT_STORE, (product_id, store_id, product_url, availability, price_int))
        product_store_id, previous_price = cursor.lastrowid, None

    if previous_price != price_int:
        cursor.execute(INSERT_PRICE_HISTORY, (product_store_id, price_int))
