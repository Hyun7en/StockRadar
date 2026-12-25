#!/bin/bash
# 운영 DB를 매일 백업한다 (#152). docker-compose.prod.yml의 backup 서비스가 실행한다.
# 시작할 때 한 번, 그 뒤로는 매일 04시(한국 시간, 이력 정리 03시 이후)에 받는다.
# 같은 때 Redis 파일도 정리한다 (#279).
set -uo pipefail
umask 077  # 회원 정보가 들어 있으므로 소유자만 읽을 수 있게
KEEP_DAYS=14

backup() {
    local file="/backups/stockradar-$(date +%Y%m%d-%H%M%S).sql.gz"
    # 다 받은 뒤에만 이름을 바꿔, 받다 만 파일이 정상 백업처럼 보이지 않게 한다
    if mysqldump -h mysql -u "$MYSQL_USER" --single-transaction --no-tablespaces stockradar | gzip > "$file.tmp"; then
        # 컨테이너는 root로 돌므로, 저장소를 받은 계정이 읽고 복사할 수 있게 소유자를 맞춘다
        chown --reference=/backup.sh /backups "$file.tmp"
        mv "$file.tmp" "$file"
        echo "$(date '+%F %T') 백업 완료: $file ($(du -h "$file" | cut -f1))"
        # 새 백업이 성공했을 때만 지운다 (계속 실패해도 마지막 백업은 남는다)
        find /backups -name 'stockradar-*.sql.gz' -mtime +$KEEP_DAYS -delete
    else
        rm -f "$file.tmp"
        echo "$(date '+%F %T') 백업 실패" >&2
        return 1
    fi
}

# Redis는 지운 값(로그인 기록, IP)도 파일에 남겨 두고, 파일을 새로 쓸 때 없앤다. 스스로는 64MB가 넘어야 새로 쓴다 (#279).
# 이 이미지에는 redis-cli가 없어 bash로 명령을 보낸다. 실패해도 백업은 계속한다
clean_redis() {
    local reply
    reply=$(timeout 10 bash -c 'exec 3<>/dev/tcp/redis/6379 && printf "BGREWRITEAOF\r\n" >&3 && head -n 1 <&3')
    case "$reply" in
        +*) echo "$(date '+%F %T') Redis 파일 정리 시작" ;;
        *) echo "$(date '+%F %T') Redis 파일 정리 실패: ${reply:-응답 없음}" >&2 ;;
    esac
}

# 인자로 once를 주면 한 번만 받고 끝낸다 (수동 백업)
if [ "${1:-}" = once ]; then
    backup
    exit
fi

while true; do
    clean_redis
    # 실패하면 다음 날까지 기다리지 않고 10분 뒤 다시
    until backup; do sleep 600; done
    now=$(date +%s)
    next=$(date -d 'today 04:00' +%s)
    [ "$next" -le "$now" ] && next=$(date -d 'tomorrow 04:00' +%s)
    sleep $((next - now))
done
