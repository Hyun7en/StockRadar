"""
크롤러 설정 (Kafka). 값은 환경변수 또는 crawlingServer/.env(KEY=VALUE)에서 읽는다.
크롤러는 DB에 직접 쓰지 않고 수집 결과를 Kafka로 보낸다 (#29). 저장은 Spring Boot가 맡는다.
.env는 git에 올리지 않는다 (.env.example 참고).
"""
import os

_ENV_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), ".env")


def _load_env_file(path=_ENV_FILE):
    if not os.path.exists(path):
        return
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            # 이미 설정된 환경변수가 우선
            os.environ.setdefault(key.strip(), value.strip())


_load_env_file()

KAFKA_BOOTSTRAP_SERVERS = os.getenv("CRAWLER_KAFKA_BOOTSTRAP_SERVERS", "localhost:9092")
CRAWL_RESULTS_TOPIC = os.getenv("CRAWLER_KAFKA_TOPIC", "crawl-results")
CRAWL_SNAPSHOTS_TOPIC = os.getenv("CRAWLER_KAFKA_SNAPSHOT_TOPIC", "crawl-snapshots")
