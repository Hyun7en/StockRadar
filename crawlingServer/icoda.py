# icoda.py
"""
아이코다 그래픽카드 수집 (ADR 0006, #40)

- 검색 페이지(GET /list/search/{검색어})의 스크립트에 검색 결과 상품번호 목록(spno)이 들어 있다.
- 실제 목록은 페이지가 보내는 POST /list/fetch(JSON)로 받는다. spno가 없으면 결과가 비어 있다.
- 그래픽카드 카테고리(100031)만 요청해 조립PC·노트북·완제품이 섞이지 않게 한다.
- 사실 정보(상품명, 가격, 재고, URL)만 다룬다. 이미지·설명은 가져오지 않는다.
"""
import asyncio
import html
import logging
import re
import urllib.parse
from dataclasses import dataclass
from typing import List, Optional

from compuzone import Collected, filter_model, USER_AGENT, REQUEST_INTERVAL_SECONDS

logger = logging.getLogger(__name__)

BASE_URL = "https://www1.icoda.co.kr"
ITEM_URL = "https://usr.icoda.co.kr/item/view/{}"
STORE_NAME = "아이코다"
CATEGORY_NAME = "GraphicsCard"

GPU_CATEGORY_NO = 100031  # 컴퓨터 부품 > 그래픽카드
PAGE_SIZE = 60  # 서버가 정한 한 페이지 상품 수
SORT_POPULAR = "100"  # 판매인기순 (페이지 기본값)
IN_STOCK_STATE = "판매중"
OUT_OF_STOCK_STATES = ("품절", "출시예정")


@dataclass(frozen=True)
class ListingItem:
    product_no: str
    name: str
    price: Optional[int]
    in_stock: Optional[bool]  # None이면 모름: 판매중인데 가격이 없거나, 처음 보는 판매상태 (#269)

    @property
    def url(self) -> str:
        return ITEM_URL.format(self.product_no)


def build_search_url(keyword: str) -> str:
    return f"{BASE_URL}/list/search/{urllib.parse.quote(keyword)}"


def parse_spno(page_html: str) -> Optional[str]:
    """검색 페이지 스크립트에서 상품번호 목록("spno":"1,2,3")을 꺼낸다."""
    match = re.search(r'"spno"\s*:\s*"([0-9,]*)"', page_html)
    return match.group(1) if match and match.group(1) else None


def build_fetch_body(keyword: str, spno: str, page: int = 1) -> dict:
    return {
        "카테고리_대": [],
        "카테고리_중": [GPU_CATEGORY_NO],
        "제조사": [],
        "브랜드": [],
        "상품유형": [],
        "spno": spno,
        "skwd": keyword.lower(),
        "s_price": "",
        "e_price": "",
        "재검색": "",
        "lod": SORT_POPULAR,
        "page": page,
    }


def _to_int(price_text) -> Optional[int]:
    digits = re.sub(r"[^0-9]", "", str(price_text or ""))
    return int(digits) if digits and int(digits) > 0 else None


def parse_fetch(data: dict) -> List[ListingItem]:
    """/list/fetch 응답에서 상품을 뽑는다. 같은 상품번호는 한 번만."""
    items, seen = [], set()
    for row in data.get("list") or []:
        product_no = str(row.get("pno") or "")
        if not product_no or product_no in seen:
            continue
        seen.add(product_no)
        # 상품명: 검색어 강조용 <span>을 지우고 앞의 "상품번호-"를 뗀다 (리스트그룹의 상품명은 옵션 이름이다)
        name = html.unescape(re.sub(r"<[^>]+>", "", row.get("상품명", "")))
        name = re.sub(rf"^\s*{product_no}-", "", name)
        # 가격: 첫 번째 옵션의 상품금액. 출시예정 등 가격이 없으면 "0"
        group = (row.get("리스트그룹") or [{}])[0]
        price = _to_int(group.get("상품금액"))
        state = row.get("판매상태")
        if state in OUT_OF_STOCK_STATES:
            in_stock = False
        else:
            in_stock = True if state == IN_STOCK_STATE and price is not None else None
        items.append(ListingItem(
            product_no=product_no,
            name=" ".join(name.split()),
            price=price,
            in_stock=in_stock,
        ))
    return items


def _headers(referer: str) -> dict:
    return {"User-Agent": USER_AGENT, "Referer": referer}


async def fetch_spno(session, keyword: str) -> Optional[str]:
    url = build_search_url(keyword)
    async with session.get(url, headers=_headers(BASE_URL + "/")) as response:
        response.raise_for_status()
        page_html = await response.text()
    return parse_spno(page_html)


async def fetch_page(session, keyword: str, spno: str, page: int) -> dict:
    async with session.post(
        f"{BASE_URL}/list/fetch",
        json=build_fetch_body(keyword, spno, page),
        headers=_headers(build_search_url(keyword)),
    ) as response:
        response.raise_for_status()
        return await response.json(content_type=None)


async def collect_model(session, model: str, max_pages: int = 5) -> Collected:
    """모델 하나의 그래픽카드를 모은다. 요청 사이에는 REQUEST_INTERVAL_SECONDS만큼 쉰다."""
    spno = await fetch_spno(session, model)
    if not spno:
        logger.warning("아이코다 '%s' 검색 결과 없음: 페이지 구조가 바뀌었거나 판매가 없음", model)
        return Collected([], complete=False)

    collected = []
    reached_end = False
    read = 0
    for page in range(1, max_pages + 1):
        await asyncio.sleep(REQUEST_INTERVAL_SECONDS)
        data = await fetch_page(session, model, spno, page)
        page_items = parse_fetch(data)
        collected.extend(filter_model(page_items, model))
        # 전체 수를 모르거나 빈 쪽이 오면 끝까지 읽었는지 알 수 없다. 같은 상품이 두 번 올 수 있어 상품이 아니라 줄 수를 센다
        rows = data.get("list") or []
        total = _to_int(data.get("total"))
        read += len(rows)
        if not rows or total is None:
            break
        if read >= total:
            reached_end = True
            break
    if not collected:
        logger.warning("아이코다 '%s' 수집 결과 0건: 응답 형식이 바뀌었거나 판매가 없음", model)
    return Collected(collected, complete=reached_end and bool(collected))
