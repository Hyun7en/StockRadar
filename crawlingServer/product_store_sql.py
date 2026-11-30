# product_store_sql.py
"""
크롤링 결과 저장 SQL (스키마: product 1 ─ N product_store 1 ─ N price_history)

- product      : 상품. model_name으로 찾는다. 지금은 판매처 상품명(SKU)을 정규화해 쓴다 (ADR 0006).
- product_store: 판매처별 URL·재고·현재가. product_url로 찾는다.
- price_history: 가격이 바뀌었을 때(또는 처음 저장할 때)만 한 줄 추가한다.

품절이면 판매처가 가격을 보여 주지 않으므로 price는 None이다.
이때 current_price는 직전 값을 유지하고, 가격 이력도 남기지 않는다.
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
    SET product_id = %s, store_id = %s, availability = %s,
        current_price = COALESCE(%s, current_price), last_updated = NOW()
    WHERE product_store_id = %s
"""
INSERT_PRODUCT_STORE = """
    INSERT INTO product_store (product_id, store_id, product_url, availability, current_price, last_updated)
    VALUES (%s, %s, %s, %s, %s, NOW())
"""

INSERT_PRICE_HISTORY = "INSERT INTO price_history (product_store_id, price, recorded_at) VALUES (%s, %s, NOW())"


def to_model_name(product_name):
    """모델명: 공백을 정리한 상품명 (VARCHAR(255))"""
    return " ".join(product_name.split())[:255]


def should_record_price(previous_price, price):
    """가격을 알 수 있고, 처음이거나 바뀌었을 때만 이력을 남긴다."""
    return price is not None and previous_price != price
