"""크롤러 한 번 실행(coroutine.main)이 보내는 메시지와 로그 (#269). 판매처와 Kafka는 흉내 낸다."""
import asyncio
import logging
import os
import pathlib
import subprocess
import sys
from types import SimpleNamespace

import pytest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent))

import compuzone  # noqa: E402
import coroutine  # noqa: E402


def item(no, in_stock):
    return compuzone.ListingItem(str(no), f"지포스 RTX 5060 {no}", 500000 if in_stock else None, in_stock)


@pytest.fixture
def run(monkeypatch, caplog):
    """판매처 한 곳, 모델 하나를 수집하고 (토픽별로 보낸 메시지, 경고와 오류 로그)를 돌려준다"""

    def run(collect_model):
        sent = {coroutine.CRAWL_RESULTS_TOPIC: [], coroutine.CRAWL_SNAPSHOTS_TOPIC: []}

        class Producer:
            def __init__(self, **kwargs):
                pass

            async def start(self):
                pass

            async def stop(self):
                pass

            async def send_and_wait(self, topic, value, key):
                sent[topic].append(value)

        monkeypatch.setattr(coroutine.messages, "AIOKafkaProducer", Producer)
        monkeypatch.setattr(coroutine, "TRACKED_MODELS", ["RTX 5060"])
        monkeypatch.setattr(coroutine, "STORES", [SimpleNamespace(
            STORE_NAME="컴퓨존", CATEGORY_NAME="GraphicsCard", collect_model=collect_model)])
        with caplog.at_level(logging.INFO):
            asyncio.run(coroutine.main())
        return sent, [record.getMessage() for record in caplog.records if record.levelno >= logging.WARNING]

    return run


def collected(items, complete=True):
    async def collect_model(session, model):
        return compuzone.Collected(items, complete)

    return collect_model


def urls(messages):
    return [message["productUrl"] for message in messages]


def test_모르는_제품은_보내지_않고_목록에는_넣는다(run):
    items = [item(1, True), item(2, None), item(3, False), item(4, None)]
    sent, warnings = run(collected(items))

    assert [(m["productUrl"], m["inStock"]) for m in sent["crawl-results"]] == [(items[0].url, True), (items[2].url, False)]
    assert sent["crawl-snapshots"][0]["productUrls"] == [i.url for i in items]
    assert len(warnings) == 1
    assert "컴퓨존 'RTX 5060'" in warnings[0] and "2건" in warnings[0]


def test_모두_모르면_결과를_하나도_보내지_않는다(run):
    items = [item(1, None), item(2, None), item(3, None)]
    sent, warnings = run(collected(items))

    assert sent["crawl-results"] == []
    assert sent["crawl-snapshots"][0]["productUrls"] == [i.url for i in items]
    assert len(warnings) == 1 and "3건" in warnings[0]


def test_모두_알면_경고가_없다(run):
    sent, warnings = run(collected([item(1, True), item(2, False)]))

    assert len(sent["crawl-results"]) == 2
    assert warnings == []


def test_시간_초과로_실패하면_로그에_오류_이름이_있다(run):
    async def collect_model(session, model):
        raise asyncio.TimeoutError()

    sent, warnings = run(collect_model)

    assert sent == {"crawl-results": [], "crawl-snapshots": []}
    assert len(warnings) == 1 and "TimeoutError" in warnings[0]


def test_로그_파일을_만들지_않는다(tmp_path):
    # 10분마다 새로 켜지면 날짜로 교체하는 파일은 교체되지 않고 계속 커진다
    code = "import coroutine; coroutine.logger.info('수집 시작')"
    result = subprocess.run([sys.executable, "-c", code], cwd=tmp_path, env={**os.environ, "PYTHONPATH": os.pathsep.join(sys.path)},
                            capture_output=True, encoding="utf-8", check=True)

    assert "[INFO] 수집 시작" in result.stderr
    assert list(tmp_path.iterdir()) == []
