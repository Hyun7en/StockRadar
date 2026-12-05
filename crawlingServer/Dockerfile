# 크롤러 이미지 (#91). coroutine.py는 1회 실행이라 CRAWL_INTERVAL_SECONDS(기본 600초)마다 반복한다 (ADR 0006: 주기는 10분 이상)
FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY *.py ./
RUN useradd --system crawler && chown crawler /app
USER crawler
CMD ["sh", "-c", "while true; do python coroutine.py; sleep ${CRAWL_INTERVAL_SECONDS:-600}; done"]
