"""추적 모델과 이름 맞추기. 같은 fixtures/model_names.json을 앱의 TrackedModelTest도 읽으므로 한쪽만 고치면 실패한다 (#251)"""
import json
import pathlib
import sys

import pytest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent))

from compuzone import model_pattern  # noqa: E402
from targets import TRACKED_MODELS  # noqa: E402

SHARED = json.loads((pathlib.Path(__file__).parent / "fixtures" / "model_names.json").read_text(encoding="utf-8"))


def test_추적_모델이_앱과_같다():
    assert TRACKED_MODELS == [model["name"] for model in SHARED["models"]]


@pytest.mark.parametrize("case", SHARED["names"], ids=lambda case: case["name"])
def test_상품_이름은_한_모델에만_맞는다(case):
    matched = [model for model in TRACKED_MODELS if model_pattern(model).search(case["name"])]
    assert matched == ([case["model"]] if case["model"] else [])
