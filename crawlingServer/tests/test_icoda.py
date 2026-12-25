import json
import pathlib
import sys

import pytest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent))

import icoda  # noqa: E402
import messages  # noqa: E402

FIXTURES = pathlib.Path(__file__).parent / "fixtures"
SEARCH_PAGE = (FIXTURES / "icoda_search_sample.html").read_text(encoding="utf-8")
FETCH = json.loads((FIXTURES / "icoda_fetch_sample.json").read_text(encoding="utf-8"))


def test_검색_페이지에서_상품번호_목록을_꺼낸다():
    assert icoda.parse_spno(SEARCH_PAGE) == "1618858,1630390,1630381,1616896,1618084"
    assert icoda.parse_spno("<html>검색결과가 없습니다</html>") is None
    assert icoda.parse_spno('"spno":""') is None


def test_목록_요청은_그래픽카드_카테고리와_페이지를_담는다():
    body = icoda.build_fetch_body("RTX 5060 Ti", "1,2,3", page=2)

    assert body["카테고리_중"] == [icoda.GPU_CATEGORY_NO]
    assert body["spno"] == "1,2,3"
    assert body["skwd"] == "rtx 5060 ti"
    assert body["page"] == 2
    assert icoda.build_search_url("RTX 5060 Ti") == "https://www1.icoda.co.kr/list/search/RTX%205060%20Ti"


def test_목록에서_상품명_가격_재고를_읽는다():
    items = {item.product_no: item for item in icoda.parse_fetch(FETCH)}

    # 같은 상품번호가 두 번 와도 한 번만
    assert list(items) == ["1616935", "1614217", "1616323", "1614772", "1616890"]
    on_sale = items["1616935"]
    assert on_sale.name == "MSI 지포스 RTX 5060 쉐도우 2X OC D7 8GB 그래픽카드"
    assert on_sale.price == 699000
    assert on_sale.in_stock is True
    assert on_sale.url == "https://usr.icoda.co.kr/item/view/1616935"


def test_품절과_출시예정은_재고_없음이다():
    items = {item.product_no: item for item in icoda.parse_fetch(FETCH)}

    assert items["1616323"].in_stock is False  # 품절 (가격은 표시됨)
    assert items["1616323"].price == 684990
    assert items["1614772"].in_stock is False  # 출시예정
    assert items["1616890"].price is None  # 가격 "0"


def first_row(**changes):
    row = {**FETCH["list"][0], **changes}
    return icoda.parse_fetch({"list": [{key: value for key, value in row.items() if value is not None}]})[0]


@pytest.mark.parametrize("changes", [
    {"리스트그룹": [{"상품금액": "0"}]},
    {"리스트그룹": None},
    {"판매상태": None},
    {"판매상태": "처음 보는 값"},
])
def test_판매중인데_가격이_없거나_판매상태를_모르면_모름이다(changes):
    assert first_row().in_stock is True
    assert first_row(**changes).in_stock is None  # (#269)


def test_모델_필터는_Ti를_섞지_않는다():
    items = icoda.parse_fetch(FETCH)

    assert {i.product_no for i in icoda.filter_model(items, "RTX 5060")} == {"1616935", "1616323", "1616890"}
    assert {i.product_no for i in icoda.filter_model(items, "RTX 5060 Ti")} == {"1614217", "1614772"}


def test_Kafka_메시지의_판매처는_아이코다다():
    item = icoda.parse_fetch(FETCH)[0]
    message = messages.to_message(item, icoda.STORE_NAME, icoda.CATEGORY_NAME)

    assert message["store"] == "아이코다"
    assert message["productUrl"] == "https://usr.icoda.co.kr/item/view/1616935"
    assert message["inStock"] is True and message["price"] == 699000
