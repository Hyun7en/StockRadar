"""목록을 끝까지 읽었을 때만 complete가 참이다 (#150). 네트워크 없이 페이지 응답을 흉내 낸다."""
import asyncio
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent))

import compuzone  # noqa: E402
import icoda  # noqa: E402
import messages  # noqa: E402


def items(start, count):
    return [compuzone.ListingItem(str(start + i), "지포스 RTX 5060 8GB", 500000, True) for i in range(count)]


def collect_compuzone(monkeypatch, pages, **kwargs):
    async def fetch_list(session, keyword, page=1):
        return pages[page - 1]

    monkeypatch.setattr(compuzone, "fetch_list", fetch_list)
    monkeypatch.setattr(compuzone, "REQUEST_INTERVAL_SECONDS", 0)
    return asyncio.run(compuzone.collect_model(None, "RTX 5060", **kwargs))


def test_컴퓨존은_마지막_페이지까지_읽는다(monkeypatch):
    result = collect_compuzone(monkeypatch, [items(0, 60), items(100, 60), items(200, 23)])

    assert len(result.items) == 143
    assert result.complete is True


def test_컴퓨존은_페이지_제한에_걸리거나_0건이면_끝까지_읽은_것이_아니다(monkeypatch):
    assert collect_compuzone(monkeypatch, [items(0, 60), items(100, 60)], max_pages=2).complete is False
    assert collect_compuzone(monkeypatch, [[]]).complete is False


def test_컴퓨존은_둘째_쪽부터_빈_응답이_오면_끝까지_읽은_것이_아니다(monkeypatch):
    result = collect_compuzone(monkeypatch, [items(0, 60), []])  # (#269)

    assert len(result.items) == 60
    assert result.complete is False


def collect_icoda_pages(monkeypatch, pages):
    """아이코다의 쪽별 응답을 그대로 흉내 낸다. 요청한 쪽 번호도 돌려준다"""
    requested = []

    async def fetch_spno(session, keyword):
        return "1,2"

    async def fetch_page(session, keyword, spno, page):
        requested.append(page)
        return pages[page - 1]

    monkeypatch.setattr(icoda, "fetch_spno", fetch_spno)
    monkeypatch.setattr(icoda, "fetch_page", fetch_page)
    monkeypatch.setattr(icoda, "REQUEST_INTERVAL_SECONDS", 0)
    return asyncio.run(icoda.collect_model(None, "RTX 5060")), requested


def rows(start, count):
    return [{"pno": start + i, "상품명": "지포스 RTX 5060", "판매상태": "판매중", "리스트그룹": [{"상품금액": "500000"}]} for i in range(count)]


def test_아이코다는_전체_수를_모르거나_빈_쪽이_오면_끝까지_읽은_것이_아니다(monkeypatch):
    # (#269)
    assert collect_icoda_pages(monkeypatch, [{"list": rows(1, 60)}])[0].complete is False
    assert collect_icoda_pages(monkeypatch, [{"list": rows(1, 5)}])[0].complete is False
    assert collect_icoda_pages(monkeypatch, [{"total": 90, "list": rows(1, 60)}, {"total": 90, "list": []}])[0].complete is False
    assert collect_icoda_pages(monkeypatch, [{"total": 90, "list": rows(1, 60)}, {"total": 90}])[0].complete is False


def test_아이코다는_전체_수만큼_읽으면_멈춘다(monkeypatch):
    # 같은 상품이 두 번 와도 전체 수는 줄 수로 센다
    result, requested = collect_icoda_pages(monkeypatch, [{"total": "62", "list": rows(1, 60)}, {"total": "62", "list": rows(60, 2)}])

    assert result.complete is True
    assert requested == [1, 2]


def collect_icoda(monkeypatch, spno, total, **kwargs):
    async def fetch_spno(session, keyword):
        return spno

    async def fetch_page(session, keyword, spno, page):
        count = min(icoda.PAGE_SIZE, total - (page - 1) * icoda.PAGE_SIZE)
        return {"total": total, "list": [
            {"pno": page * 1000 + i, "상품명": "지포스 RTX 5060", "판매상태": "판매중", "리스트그룹": [{"상품금액": "500000"}]}
            for i in range(count)]}

    monkeypatch.setattr(icoda, "fetch_spno", fetch_spno)
    monkeypatch.setattr(icoda, "fetch_page", fetch_page)
    monkeypatch.setattr(icoda, "REQUEST_INTERVAL_SECONDS", 0)
    return asyncio.run(icoda.collect_model(None, "RTX 5060", **kwargs))


def test_아이코다도_같은_규칙이다(monkeypatch):
    assert collect_icoda(monkeypatch, "1,2", 120).complete is True
    assert collect_icoda(monkeypatch, "1,2", 121, max_pages=2).complete is False
    assert collect_icoda(monkeypatch, None, 0).complete is False


def test_목록_메시지는_백엔드가_읽는_형식이다():
    assert messages.to_snapshot(items(7, 1), "컴퓨존", "RTX 5060") == {
        "store": "컴퓨존",
        "model": "RTX 5060",
        "productUrls": ["https://www.compuzone.co.kr/product/product_detail.htm?ProductNo=7"],
    }
