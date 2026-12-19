#!/bin/bash
# 백업 파일로 운영 DB를 되돌린다 (#152). 지금 DB의 내용은 백업 시점으로 바뀐다.
#   deploy/restore.sh backups/stockradar-20261219-040000.sql.gz
set -euo pipefail
cd "$(dirname "$0")/.."
compose="docker compose -f docker-compose.prod.yml"
file="${1:-}"

if [ ! -f "$file" ]; then
    echo "사용법: deploy/restore.sh backups/파일이름.sql.gz" >&2
    exit 1
fi
gzip -t "$file"

echo "$file 로 되돌립니다. 이 백업 이후에 저장된 회원·게시글·가격 이력은 사라집니다."
read -rp "계속하려면 restore 라고 입력하세요: " answer
[ "$answer" = restore ] || { echo "취소했습니다."; exit 1; }

$compose up -d --wait mysql
$compose stop app crawler
echo "지금 상태를 먼저 백업합니다."
$compose run --rm --no-deps backup once

# 백업 이후에 생긴 테이블이 남지 않도록 DB를 비우고 넣는다
$compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -e "DROP DATABASE IF EXISTS stockradar; CREATE DATABASE stockradar"'
gunzip -c "$file" | $compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot stockradar'

$compose up -d app crawler
echo "복구했습니다. 앱 로그를 확인하세요: $compose logs -f app"
