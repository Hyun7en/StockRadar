# compuzone.py
"""
컴퓨존 그래픽카드 수집 (ADR 0006)

- 목록 한 번으로 제품명·가격·재고를 얻는다. 상세 페이지는 링크용으로만 쓴다.
- 응답은 CP949(EUC-KR) HTML.
- 사실 정보(제품명, 가격, 재고, URL)만 다룬다. 이미지·설명은 가져오지 않는다.
"""
import asyncio
import logging
import re
import urllib.parse
from dataclasses import dataclass
from typing import List, Optional

from bs4 import BeautifulSoup

logger = logging.getLogger(__name__)

BASE_URL = "https://www.compuzone.co.kr"
STORE_NAME = "컴퓨존"
CATEGORY_NAME = "GraphicsCard"

# 컴퓨터 부품(4) > 그래픽카드(1016). 빼면 완제품 PC·중고·워크스테이션이 섞인다.
# 그 아래는 NVIDIA(2043)와 AMD(2042)로 나뉘어, 비워 두어야 지포스와 라데온이 모두 나온다 (#432)
GPU_CATEGORY = {"BigDivNo": "4", "MediumDivNo": "1016", "DivNo": ""}
PAGE_SIZE = 60
REQUEST_INTERVAL_SECONDS = 3  # 요청 사이 최소 간격
USER_AGENT = "Mozilla/5.0 (compatible; StockRadarBot/1.0; +https://github.com/Hyun7en/StockRadar)"


@dataclass(frozen=True)
class ListingItem:
    product_no: str
    name: str
    price: Optional[int]  # 품절이면 None (목록에 가격이 표시되지 않음)
    in_stock: Optional[bool]  # None이면 모름: 품절 표시도 가격도 없다. 결과를 보내지 않는다 (#269)

    @property
    def url(self) -> str:
        return f"{BASE_URL}/product/product_detail.htm?ProductNo={self.product_no}"


@dataclass(frozen=True)
class Collected:
    """모델 하나의 수집 결과. complete는 목록을 끝까지 읽었다는 뜻이다 (여기 없는 제품 = 목록에서 사라진 제품, #150)"""
    items: list
    complete: bool


def build_list_url(keyword: str, page: int = 1) -> str:
    params = {
        "actype": "list",
        "SearchType": "",  # 소분류를 정하지 않을 때 컴퓨존 화면이 보내는 값
        "SearchText": keyword,  # 서버가 UTF-8로 받아 CP949로 변환한다
        "PreOrder": "sale_order",
        "PageCount": PAGE_SIZE,
        "StartNum": (page - 1) * PAGE_SIZE,
        "PageNum": page,
        "ListType": 0,
        **GPU_CATEGORY,
        "MinPrice": 0,
        "MaxPrice": 0,
    }
    return f"{BASE_URL}/search/search_list.php?{urllib.parse.urlencode(params, quote_via=urllib.parse.quote)}"


def _to_int(price_text: Optional[str]) -> Optional[int]:
    if not price_text:
        return None
    digits = re.sub(r"[^0-9]", "", price_text)
    return int(digits) if digits and int(digits) > 0 else None


def _is_coming(name_link, image_id: str) -> bool:
    """그 제품 칸(제품명과 이미지를 함께 담은 가장 작은 요소)에 "입고예정"이 적혀 있는지"""
    block = next((parent for parent in name_link.parents if parent.find(id=image_id)), None)
    return block is not None and "입고예정" in block.get_text()


def parse_list(html: str) -> List[ListingItem]:
    """목록 HTML에서 제품을 뽑는다. 같은 제품 번호는 한 번만."""
    soup = BeautifulSoup(html, "html.parser")
    items, seen = [], set()
    for name_link in soup.select("a.prd_info_name.prdTxt"):
        match = re.search(r"ProductNo=(\d+)", name_link.get("href", ""))
        if not match or match.group(1) in seen:
            continue
        product_no = match.group(1)
        seen.add(product_no)

        price_div = soup.find("div", class_="prd_price", attrs={"data-pricetable": product_no})
        price = None
        if price_div is not None:
            price = _to_int(price_div.get("data-discountprice")) or _to_int(price_div.get("data-price"))

        # 품절 표시는 제품 이미지 영역(prd_info_main_img_{번호})에 있다
        image_id = f"prd_info_main_img_{product_no}"
        image_link = soup.find(id=image_id)
        sold_out = image_link is not None and image_link.find(class_="sold_out_dimmed") is not None
        if sold_out or (price is None and _is_coming(name_link, image_id)):
            in_stock = False
        else:
            in_stock = True if price is not None else None

        items.append(ListingItem(
            product_no=product_no,
            name=" ".join(name_link.get_text().split()),
            price=price,
            in_stock=in_stock,
        ))
    return items


def model_pattern(model: str) -> re.Pattern:
    """
    'RX 9070'이 'RX 9070 XT'·'RX 9070 GRE'와 섞이지 않도록 정확히 그 모델만 매칭. 앱의 TrackedModel과 같은 규칙이다 (ADR 0026).
    'Ti벤투스', 'Ti16GB'처럼 붙여 쓴 이름도 끊을 수 있게 \\b 대신 영문자가 이어지는지만 본다.
    """
    body = r"\s*".join(re.escape(word) for word in model.split())
    end = r"(?![0-9])" if model[-1].isdigit() else r"(?![A-Za-z])"
    return re.compile(rf"(?<![0-9A-Za-z]){body}{end}(?!\s*(?:Ti|Super|XTX|XT|GRE)(?![A-Za-z]))", re.IGNORECASE)


def filter_model(items: List[ListingItem], model: str) -> List[ListingItem]:
    pattern = model_pattern(model)
    return [item for item in items if pattern.search(item.name)]


async def fetch_list(session, keyword: str, page: int = 1) -> List[ListingItem]:
    url = build_list_url(keyword, page)
    async with session.get(url, headers={
        "User-Agent": USER_AGENT,
        "X-Requested-With": "XMLHttpRequest",
        "Referer": f"{BASE_URL}/search/search.htm",
    }) as response:
        response.raise_for_status()
        raw = await response.read()
    return parse_list(raw.decode("cp949", errors="replace"))


async def collect_model(session, model: str, max_pages: int = 5) -> Collected:
    """모델 하나의 그래픽카드를 모은다. 페이지 사이에는 REQUEST_INTERVAL_SECONDS만큼 쉰다."""
    collected = []
    reached_end = False
    for page in range(1, max_pages + 1):
        if page > 1:
            await asyncio.sleep(REQUEST_INTERVAL_SECONDS)
        page_items = await fetch_list(session, model, page)
        collected.extend(filter_model(page_items, model))
        if len(page_items) < PAGE_SIZE:
            # 둘째 쪽부터 0건이면 응답이 잘못된 것일 수 있다. 제품 수가 60의 배수일 때도 목록을 보내지 않게 되지만 해가 없다
            reached_end = bool(page_items)
            break
    if not collected:
        logger.warning("컴퓨존 '%s' 수집 결과 0건: 페이지 구조가 바뀌었거나 판매가 없음", model)
    return Collected(collected, complete=reached_end and bool(collected))
