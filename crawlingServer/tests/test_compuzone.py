import pathlib
import sys
import urllib.parse

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent))

import compuzone  # noqa: E402
import messages  # noqa: E402
from datetime import datetime, timezone  # noqa: E402
import json  # noqa: E402

SAMPLE = (pathlib.Path(__file__).parent / "fixtures" / "compuzone_list_sample.html").read_bytes().decode("cp949")


def test_목록에서_상품번호_이름_가격_재고를_읽는다():
    items = {item.product_no: item for item in compuzone.parse_list(SAMPLE)}

    assert set(items) == {"1234579", "1353723", "1242692"}
    ti = items["1234579"]
    assert ti.name == "[MSI] 지포스 RTX 5060 Ti 벤투스 2X OC 플러스 D7 8GB"
    assert ti.price == 779000
    assert ti.in_stock is True
    assert ti.url == "https://www.compuzone.co.kr/product/product_detail.htm?ProductNo=1234579"


def test_품절_상품은_재고_없음이고_가격이_없다():
    sold_out = next(item for item in compuzone.parse_list(SAMPLE) if item.product_no == "1242692")

    assert sold_out.in_stock is False
    assert sold_out.price is None


def test_모델_필터는_Ti를_섞지_않는다():
    items = compuzone.parse_list(SAMPLE)

    assert {i.product_no for i in compuzone.filter_model(items, "RTX 5060")} == {"1353723", "1242692"}
    assert {i.product_no for i in compuzone.filter_model(items, "RTX 5060 Ti")} == {"1234579"}
    assert compuzone.filter_model(items, "RTX 5070") == []


def test_모델_패턴은_다른_번호와_접미사를_구분한다():
    pattern = compuzone.model_pattern("RTX 5060")

    assert pattern.search("지포스 RTX 5060 8GB")
    assert pattern.search("지포스 RTX5060 8GB")
    assert not pattern.search("지포스 RTX 5060 Ti 8GB")
    assert not pattern.search("지포스 RTX 50600")
    assert not pattern.search("지포스 RTX 5060 SUPER")
    assert compuzone.model_pattern("RTX 5060 Ti").search("RTX 5060Ti 16GB")


def test_목록_URL은_그래픽카드_카테고리와_페이지를_담는다():
    url = compuzone.build_list_url("RTX 5060 Ti", page=2)
    query = urllib.parse.parse_qs(urllib.parse.urlparse(url).query)

    assert url.startswith("https://www.compuzone.co.kr/search/search_list.php?")
    assert query["SearchText"] == ["RTX 5060 Ti"]
    assert query["BigDivNo"] == ["4"] and query["MediumDivNo"] == ["1016"] and query["DivNo"] == ["2043"]
    assert query["PageNum"] == ["2"] and query["StartNum"] == [str(compuzone.PAGE_SIZE)]


def test_Kafka_메시지는_백엔드가_읽는_형식이다():
    items = {item.product_no: item for item in compuzone.parse_list(SAMPLE)}
    at = datetime(2026, 11, 30, 14, 40, 8, tzinfo=timezone.utc)

    in_stock = messages.to_message(items["1234579"], compuzone.STORE_NAME, compuzone.CATEGORY_NAME, at)
    sold_out = messages.to_message(items["1242692"], compuzone.STORE_NAME, compuzone.CATEGORY_NAME, at)

    assert in_stock == {
        "store": "컴퓨존",
        "category": "GraphicsCard",
        "productName": "[MSI] 지포스 RTX 5060 Ti 벤투스 2X OC 플러스 D7 8GB",
        "productUrl": "https://www.compuzone.co.kr/product/product_detail.htm?ProductNo=1234579",
        "inStock": True,
        "price": 779000,
        "crawledAt": "2026-11-30T14:40:08Z",
    }
    assert sold_out["inStock"] is False and sold_out["price"] is None
    # 한글이 깨지지 않은 UTF-8 JSON
    assert json.loads(messages.serialize(sold_out).decode("utf-8"))["productName"].startswith("[MSI] 지포스")
