"""예시 데이터(demo.py): 시각만으로 값이 정해지고, 실제 판매처가 섞이지 않는다 (#193)"""
import asyncio
import json
import pathlib
import sys
from datetime import datetime, timedelta, timezone

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent))

import demo  # noqa: E402
from compuzone import model_pattern  # noqa: E402
from targets import TRACKED_MODELS  # noqa: E402

NOW = datetime(2026, 12, 21, 12, 0, tzinfo=timezone.utc)
REGULAR = [listing for listing in demo.LISTINGS if not listing.fast]
FAST = [listing for listing in demo.LISTINGS if listing.fast]


def test_모델마다_예시몰_두_곳의_상품과_재고가_자주_바뀌는_상품이_있다():
    for model in TRACKED_MODELS:
        matched = [listing for listing in demo.LISTINGS if model_pattern(model).search(listing.name)]
        assert {listing.store for listing in matched} == {"예시몰 A", "예시몰 B"}
        assert sum(listing.fast for listing in matched) == 1


def test_이름과_링크에_실제_판매처가_없고_링크는_겹치지_않는다():
    urls = [listing.url for listing in demo.LISTINGS]
    assert len(set(urls)) == len(urls)
    for listing in demo.LISTINGS:
        assert listing.name.startswith("[예시]")
        assert listing.url.startswith(f"{demo.SITE_URL}/about?item=")


def test_자주_바뀌는_상품만_주소가_fast로_끝난다():
    """앱의 DemoCleanupScheduler가 이 주소로 찾아 재입고 알림을 보낸 관심 등록을 해제하고, 화면도 이 주소로 안내를 띄운다 (#201)"""
    assert all(listing.fast == listing.url.endswith("-fast") for listing in demo.LISTINGS)


def test_자주_바뀌는_상품은_5분마다_재고가_뒤집힌다():
    for listing in FAST:
        states = [demo.state(listing, NOW + timedelta(minutes=5 * i)).in_stock for i in range(6)]
        assert states in ([True, False] * 3, [False, True] * 3)


def test_같은_시각이면_다시_켜도_값이_같고_품절이면_가격이_없다():
    for listing in demo.LISTINGS:
        item = demo.state(listing, NOW)
        assert item == demo.state(listing, NOW)
        assert (item.price is not None) == item.in_stock


def test_지난_이력은_바뀐_때만_시간_순서로_있고_지금_값으로_끝난다():
    for listing in REGULAR:
        points = list(demo.history(listing, NOW))
        times = [when for _, when in points]
        assert times == sorted(times)
        assert times[0] == NOW - timedelta(days=90)
        assert times[-1] <= NOW
        assert all(before[0] != after[0] for before, after in zip(points, points[1:]))
        assert points[-1][0] == demo.state(listing, NOW)
        assert len({item.price for item, _ in points if item.price}) > 5


class FakeSession:
    """GET마다 정해 둔 응답을 주는 aiohttp 세션"""

    def __init__(self, reply):
        self.reply = reply

    def get(self, url, params):
        reply = self.reply

        class Response:
            async def __aenter__(self):
                return self

            async def __aexit__(self, *_):
                return False

            def raise_for_status(self):
                pass

            async def json(self):
                return reply(params["model"])

        return Response()


def test_저장된_상품의_주소를_모델마다_상품_목록_API에서_읽는다():
    def reply(model):
        return {"success": True, "data": [{"product": {"productUrl": f"https://demo/{model}"}, "dailyStock": []}]}

    assert asyncio.run(demo.saved_urls(FakeSession(reply))) == {
        "https://demo/rtx3050", "https://demo/rtx5060", "https://demo/rtx5060ti", "https://demo/rtx5070"}
    assert asyncio.run(demo.saved_urls(FakeSession(lambda _: {"success": True, "data": []}))) == set()


def test_상품_목록_API의_응답에_demo가_읽는_주소가_있다():
    """앱의 응답 모양(openapi.json)이 바뀌면 예시 데이터 전송이 멈추므로 여기서 먼저 알게 한다 (#249)"""
    openapi = pathlib.Path(__file__).resolve().parents[2] / "frontend" / "openapi.json"
    spec = json.loads(openapi.read_text(encoding="utf-8"))

    def schema(ref):
        return spec["components"]["schemas"][ref.rsplit("/", 1)[-1]]["properties"]

    content = spec["paths"]["/api/v1/products"]["get"]["responses"]["200"]["content"]
    data = schema(next(iter(content.values()))["schema"]["$ref"])["data"]
    product = schema(schema(data["items"]["$ref"])["product"]["$ref"])
    assert "productUrl" in product
