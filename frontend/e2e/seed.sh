#!/bin/bash
# 브라우저 테스트용 데이터: 회원과 관리자 한 명씩(DB에 직접)과 상품 한 개(크롤러처럼 Kafka로). 여러 번 실행해도 된다.
# 로컬·CI 전용이다. docker-compose.yml의 컨테이너와 떠 있는 앱이 필요하다.
set -euo pipefail

mysql() {
    docker exec -i stockradar-mysql sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" mysql --default-character-set=utf8mb4 -u"$MYSQL_USER" -N stockradar'
}

# 비밀번호: E2e-pass1! (BCrypt)
mysql <<'SQL'
INSERT INTO member (member_id, member_pw, nickname, role, created_at, last_modified_at)
VALUES ('e2e@example.com', '$2a$14$SQGURJsxWBW6arNZ6Q59XONW5.WZE0OWd.9EWrz5BLuV2vPJ5uyJG', '테스트회원', 'MEMBER', NOW(6), NOW(6)),
       ('e2e-admin@example.com', '$2a$14$SQGURJsxWBW6arNZ6Q59XONW5.WZE0OWd.9EWrz5BLuV2vPJ5uyJG', 'E2E운영자', 'ADMIN', NOW(6), NOW(6))
ON DUPLICATE KEY UPDATE member_pw = VALUES(member_pw);
SQL

# 가격을 한 번 바꿔 그래프에 그릴 이력을 만든다. 이력은 crawledAt 시각으로 남으므로 1초 띄운다
url="https://example.com/e2e/rtx5070"
for price in 920000 890000; do
    echo "$url|{\"store\":\"컴퓨존\",\"category\":\"GraphicsCard\",\"productName\":\"E2E 지포스 RTX 5070 테스트 12GB\",\"productUrl\":\"$url\",\"inStock\":true,\"price\":$price,\"crawledAt\":\"$(date -u +%Y-%m-%dT%H:%M:%SZ)\"}"
    sleep 1
done | docker exec -i stockradar-kafka /opt/kafka/bin/kafka-console-producer.sh \
    --bootstrap-server localhost:9092 --topic crawl-results --property parse.key=true --property 'key.separator=|'

# 앱이 메시지를 저장할 때까지 기다린다
for _ in $(seq 30); do
    if [ "$(echo "SELECT COUNT(*) FROM product_store WHERE product_url = '$url' AND current_price = 890000" | mysql)" = 1 ]; then
        echo "테스트 데이터 준비 완료"
        exit 0
    fi
    sleep 2
done
echo "상품이 저장되지 않았습니다. 앱이 떠 있는지 확인하세요." >&2
exit 1
