# 배포

화면(React)은 Vercel에, 백엔드 전체(Spring·MySQL·Redis·Kafka·예시 데이터)는 VM 한 대에 docker compose로 올린다. 공개 서버는 실제 크롤러 대신 예시 데이터(`crawlingServer/demo.py`)로 운영한다 ([ADR 0020](adr/0020-public-demo-data.md)). 브라우저는 Vercel 주소 하나만 보고, Vercel이 `/api`·`/oauth2`·`/login/oauth2`를 백엔드로 넘긴다 ([ADR 0010](adr/0010-frontend-react.md)).

```
브라우저 ─ https://DOMAIN (Vercel) ─ rewrites ─ https://BACKEND_DOMAIN (VM: Caddy → app:8099)
                                                    app ─ mysql, redis, kafka ← crawler(예시 데이터, 1분마다)
```

| 이름 | 예 | 쓰는 곳 |
|---|---|---|
| `DOMAIN` | `stockradar.vercel.app` | 사용자가 여는 주소. OAuth redirect URI, 메일 링크 |
| `BACKEND_DOMAIN` | `api.example.com` | VM. Caddy가 HTTPS 인증서를 받고, `frontend/vercel.json`이 이 주소로 넘긴다 |

## 1. VM 준비

- 메모리 4GB 이상(컨테이너 제한 합계 약 2.8GB), Ubuntu, Docker Engine + Compose 플러그인.
- 방화벽(보안 그룹)은 22, 80, 443만 연다. MySQL·Redis·Kafka는 compose 내부망에만 있고 포트를 열지 않는다.
- `BACKEND_DOMAIN`의 DNS A 레코드를 VM 공인 IP로 지정한다. 도메인이 없으면 DuckDNS 같은 무료 하위 도메인도 된다. 80 포트가 열려 있어야 Let's Encrypt 인증서가 발급된다.

## 2. 백엔드 띄우기 (VM)

```bash
git clone https://github.com/Hyun7en/StockRadar.git && cd StockRadar
git checkout main
cp .env.example .env && chmod 600 .env   # 값 채우기 (아래)
docker compose -f docker-compose.prod.yml up -d --build
docker compose -f docker-compose.prod.yml logs -f app   # "Started StockradarApplication" 확인
curl https://BACKEND_DOMAIN/api/v1/product-models        # {"success":true,...}
```

`.env`에 채울 것:
- `DB_USERNAME`, `DB_PASSWORD`: MySQL 컨테이너가 처음 뜰 때 이 계정을 만든다 (`DB_URL`은 compose가 채운다).
- `DOMAIN`, `BACKEND_DOMAIN`
- OAuth `*_CLIENT_ID/SECRET`, `MAIL_USERNAME/PASSWORD`(Gmail 앱 비밀번호). `*_CLIENT_ID`가 하나라도 비면 앱이 뜨지 않는다.
- `WITHDRAWN_ACCOUNT_KEY`: 탈퇴한 계정이 30일 동안 다시 가입하지 못하게 막는 값을 만드는 키. `openssl rand -hex 32`로 만들어 넣는다. 비었거나 32자보다 짧으면 앱이 뜨지 않는다. 키를 바꾸면 그때까지 막아 둔 계정이 모두 풀린다 ([ADR 0017](adr/0017-member-withdrawal.md)).
- `COOLSMS_*`는 비워 둔다. 공개 사이트에서는 문자를 보내지 않는다 ([ADR 0021](adr/0021-public-site-login.md)).
- `ADMIN_EMAIL`: Redis가 멈췄을 때 알림 메일을 받을 주소. 비워 두면 메일 없이 로그만 남는다.
- `DISCORD_BOT_TOKEN`: 비워 두면 봇 없이 뜨고 디스코드 알림만 발송 실패로 기록된다.
- `DISCORD_SERVER_ID`: 회원이 탈퇴하면서 고르면 봇이 내보낼 StockRadar 디스코드 서버의 번호. 디스코드 설정에서 개발자 모드를 켜고 서버 이름을 오른쪽 클릭해 "서버 ID 복사하기"로 얻는다. 봇에 "멤버 추방하기" 권한을 주고, 봇의 역할을 회원들의 역할보다 위에 둔다. 비워 두거나 봇에 그 권한이 없으면 이 기능이 꺼지고 탈퇴 화면에도 나오지 않는다.
- `REDIS_HOST`, `REDIS_PORT`, `KAFKA_BROKER`는 compose가 채우므로 비워 둔다.

업데이트: `git pull && docker compose -f docker-compose.prod.yml up -d --build`
로그는 `docker compose -f docker-compose.prod.yml logs --since 1h app`으로 본다. 컨테이너마다 최근 100MB까지 남고, 컨테이너를 새로 만들면(업데이트) 그 전 로그는 사라진다. Caddy 로그에는 방문자의 IP와 요청 헤더를 남기지 않는다 (`deploy/Caddyfile`).
DB 데이터는 `mysql-data`, 로그인 세션은 `redis-data`, 글에 붙인 사진은 `uploads` 볼륨에 남는다. `down -v`는 데이터를 지우므로 쓰지 않는다.

## 3. 프론트 띄우기 (Vercel)

1. `frontend/vercel.json`의 `YOUR-BACKEND-DOMAIN`을 실제 `BACKEND_DOMAIN`으로 바꿔 커밋한다.
2. Vercel에서 이 저장소를 Import → Root Directory `frontend`, Framework Vite (빌드 `npm run build`, 출력 `dist`). Production Branch는 `main`.
3. 배포된 주소가 `DOMAIN`과 같은지 확인한다. 다르면 VM의 `.env`를 고치고 `up -d`로 다시 띄운다.

## 4. 소셜 로그인 콘솔

각 콘솔의 redirect URI를 프론트 주소로 등록한다. 로그인 쿠키가 프론트 도메인에 붙어야 하기 때문이다.

- 구글: `https://DOMAIN/login/oauth2/code/google`
- 디스코드: `https://DOMAIN/login/oauth2/code/discord`

## 5. 공개 전 확인

- [ ] `frontend/src/legal.ts`의 세 값(연락 이메일, 시행일, 서버 업체)을 채우고 배포한다. 비어 있으면 이용약관과 개인정보 처리방침에 "공개 전에 정합니다"로 보인다.
  - 이메일은 꼭 있어야 한다. 고객문의는 로그인해야 쓸 수 있어, 비회원이 개인정보나 권리 침해를 알릴 방법이 이메일뿐이다.
  - 서버 업체가 외국 회사이거나 서버가 외국에 있으면 처리방침의 "국외 이전"(`frontend/src/pages/PrivacyPage.tsx`)에도 그 회사를 더한다.
- [ ] 처리방침에 적은 외국 회사(Vercel, Google, Discord)의 이름과 연락처가 바뀌지 않았는지 각 회사의 처리방침에서 확인한다.
- [ ] 관리자로 쓸 구글 계정에 2단계 인증을 켠다. 관리자는 구글로만 로그인하고, 사이트 비밀번호를 만들지 않으며, "로그인 상태 유지"를 고르지 않는다. 비밀번호 재설정 메일도 이 계정으로 오므로 2단계 인증이 함께 막아 준다.
- [ ] VM의 로그인 기록(SSH)이 1년 동안 남게 설정한다. DB에 직접 들어가서 본 것은 관리자 접속기록에 남지 않는다. 방법은 서버를 정한 뒤 적는다.

### 배포 후 확인

- [ ] `https://DOMAIN` 접속, 화면 위에 "예시 데이터" 안내가 있고 상품 화면에 `[예시]` 상품만 보인다 (앱이 뜬 뒤 1~2분). 상품 이름을 누르면 우리 사이트의 소개 화면이 열린다.
- [ ] 구글과 디스코드 로그인이 끝나면 `https://DOMAIN`으로 돌아오고, 새로고침 후에도 유지된다.
- [ ] 이메일로 가입하면 인증번호 메일이 오고, 가입한 뒤 로그인된다. 로그인 화면에 회원가입은 있고 아이디 찾기는 없다 (#361).
- [ ] 소셜 계정으로 로그인해 "5분마다 재고 변경" 상품을 등록하면 메일이 온다. 재고가 들어왔다는 메일이 오면 1분 안에 내 정보의 내 상품에서 사라진다.
- [ ] 로그인 실패를 몇 번 낸 뒤 VM에서 `docker compose -f docker-compose.prod.yml exec redis redis-cli --scan --pattern 'RATE:LOGIN_FAIL_IP:*'`의 IP가 내 공인 IP다. Vercel IP가 보이면 IP 기준 제한이 모든 사용자를 하나로 센다.
- [ ] 브라우저 개발자 도구에서 `/api` 응답 헤더의 `x-vercel-cache`가 `HIT`가 아니다.
- [ ] 홈과 `/products`의 응답 헤더에 `X-Robots-Tag: noindex`가 있고, `/robots.txt`가 글자로 열린다 (검색에 나오지 않게, #325).

### 관리자 계정과 글 정리

관리자는 소셜 로그인으로 가입한 뒤 DB에서 바꾼다. 남의 글과 댓글은 관리자로 로그인해 그 글 화면이나 관리자의 신고 탭에서 지운다.

```bash
docker compose -f docker-compose.prod.yml exec mysql mysql -uroot -p stockradar   # 비밀번호는 DB_PASSWORD
```
```sql
SELECT member_code, member_id, role FROM member;
UPDATE member SET role = 'ADMIN' WHERE member_code = 내_번호;
```

권한을 주거나 뺄 때마다 날짜, 회원 번호, 이유를 적어 3년 동안 둔다. 저장소가 아니라 나만 보는 곳에 적는다. 접속기록에는 회원 번호만 있어서, 그 번호가 누구인지도 이것으로 안다.

### 매달 할 일

- [ ] 보낸 Gmail 계정의 보낸편지함을 비우고 **휴지통도 비운다.** 탈퇴한 회원에게 보낸 메일도 여기 남는다. 처리방침에 두 달 안에 없어진다고 적었는데, 휴지통에 두면 30일이 더 걸려 넘길 수 있다.
- [ ] 연락 이메일로 받은 메일 가운데 처리와 답장이 끝난 것을 지우고, 그 계정의 보낸편지함과 휴지통도 비운다. 아직 처리하지 않은 것은 남긴다.
- [ ] 관리자 접속기록을 훑어본다. 모르는 IP나 하지 않은 일이 있는지 본다. 기록은 1년이 지나면 저절로 지워진다 ([ADR 0030](adr/0030-admin-access-log.md)).

```bash
docker compose -f docker-compose.prod.yml exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot stockradar -e "SELECT accessed_at, member_code, ip, method, path FROM admin_access_log WHERE accessed_at >= NOW() - INTERVAL 1 MONTH ORDER BY accessed_at"'
```

## 6. DB 백업과 복구

`backup` 컨테이너가 시작할 때 한 번, 그 뒤로 매일 04시에 `backups/stockradar-날짜-시각.sql.gz`를 만든다. 14일 지난 파일은 지운다. 회원 정보가 들어 있으므로 저장소나 공개된 곳에 올리지 않는다.

```bash
docker compose -f docker-compose.prod.yml ps backup      # healthy면 최근 26시간 안에 백업됨
docker compose -f docker-compose.prod.yml logs backup    # 백업 완료·실패 기록
docker compose -f docker-compose.prod.yml run --rm --no-deps backup once   # 지금 바로 백업
deploy/restore.sh backups/stockradar-20261219-040000.sql.gz                # 복구
```

- 복구하면 DB가 백업 시점으로 돌아간다. 스크립트가 앱과 크롤러를 멈추고, 지금 상태를 먼저 백업한 뒤 되돌린다.
- 되돌릴 수 있는 것은 백업을 받은 시점까지다. 그 뒤의 변경은 되살릴 수 없다. MySQL의 변경 기록(binlog)은 지운 회원 정보가 30일 남아서 껐다.
- **서버 밖에도 복사한다.** 디스크가 고장 나면 백업도 함께 사라진다. 가장 쉬운 방법은 내 PC에서 주기적으로 받는 것이다. 아래 명령은 받기에 성공했을 때만 PC에서도 14일 지난 백업을 지운다. 지운 회원의 정보가 백업에 16일 넘게 남지 않아야 하므로, 더 받지 않을 때는 PC에 남은 백업도 직접 지운다.
- 첫 배포 뒤와 큰 변경 전에 복구가 되는지 한 번 해 본다.
- 복구하면 백업 뒤에 탈퇴한 회원과 지운 글, 댓글이 되살아난다. 아래 방법으로 찾는다.
- 관리자 접속기록도 백업한 때로 돌아간다. 복구하기 전에 "매달 할 일"의 접속기록 명령 끝에 `> access-log.txt`를 붙여 결과를 파일로 남기고 1년 동안 둔다.

```bash
mkdir -p ~/stockradar-backups
rsync -a VM주소:StockRadar/backups/ ~/stockradar-backups/ && find ~/stockradar-backups -maxdepth 1 -name 'stockradar-*.sql.gz' -mtime +14 -delete
```

`backup` 컨테이너는 같은 때 Redis 파일도 정리한다. Redis는 지운 로그인 기록과 IP를 파일에 남겨 두고, 파일을 새로 쓸 때 없앤다. 로그의 "Redis 파일 정리 실패"가 되풀이되면 `redis` 컨테이너를 확인한다.

### 복구한 뒤 되살아난 것 찾기

되돌리기 전과 뒤에 남아 있는 번호를 적어 비교한다. 이름이나 이메일은 적지 않는다. 세 단계를 같은 터미널에서 하나씩 실행한다. 한꺼번에 붙여 넣으면 복구를 확인하는 질문이 다음 줄을 답으로 읽어 취소된다.

1. 되돌리기 전

```bash
alive() {
  docker compose -f docker-compose.prod.yml exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N stockradar' <<'SQL' | sort
SELECT 'member', member_code FROM member
UNION ALL SELECT 'board', board_id FROM board WHERE deleted_at IS NULL
UNION ALL SELECT 'comment', comment_id FROM comments WHERE deleted_at IS NULL
SQL
}
alive > before.txt
```

2. 되돌리기. `restore`를 입력하고 끝날 때까지 기다린다

```bash
deploy/restore.sh backups/stockradar-20261219-040000.sql.gz
```

3. 비교. 되살아난 회원, 글, 댓글의 번호가 나온다

```bash
alive > after.txt
comm -13 before.txt after.txt
```

- 글과 댓글은 관리자로 로그인해 그 글 화면에서 다시 지운다.
- 회원을 다시 지우는 명령은 아직 없다. 여러 테이블을 순서대로 지워야 한다(`MemberWithdrawalService`).
- DB가 망가져 `before.txt`를 만들 수 없거나 비어 있으면 이 방법으로 찾을 수 없다. 비어 있는 채로 비교하면 모두 되살아난 것으로 나온다.

### 글에 붙인 사진

사진은 DB가 아니라 `uploads` 볼륨에 파일로 있어서 **위의 DB 백업에 들어가지 않는다.** 내 PC에서 따로 받는다. 모두 합쳐 5GB까지다.

```bash
# 받기: 내 PC의 ~/stockradar-uploads 에 모은다 (전에 받은 파일은 지우지 않는다)
mkdir -p ~/stockradar-uploads
ssh VM주소 'cd StockRadar && docker compose -f docker-compose.prod.yml exec -T app tar -C /app/uploads -c .' | tar -x -C ~/stockradar-uploads
# 되돌리기
tar -C ~/stockradar-uploads -c . | ssh VM주소 'cd StockRadar && docker compose -f docker-compose.prod.yml exec -T app tar -C /app/uploads -x'
```

서버에서 지운 사진도 받아 둔 폴더에는 남는다. 오래 둘 필요가 없으면 폴더를 비우고 새로 받는다.

관리자가 글을 지우면 사진은 바로 안 보이지만, 파일은 약 3개월 뒤 글과 함께 지워진다. **파일을 당장 없애야 하면** 화면에서 글을 먼저 지우고 VM에서 파일을 지운다. DB의 줄은 그대로 두면 나중에 정리된다.

```bash
# 글의 사진 번호를 본다 (글 주소 /boards/글_번호). 비밀번호는 DB_PASSWORD
docker compose -f docker-compose.prod.yml exec mysql mysql -uroot -p stockradar -e 'SELECT image_id FROM board_image WHERE board_id = 글_번호'
docker compose -f docker-compose.prod.yml exec app rm -f /app/uploads/사진_번호.jpg /app/uploads/사진_번호-small.jpg
```

`-small`은 글 목록에 보이는 작은 사진이다. 받아 둔 폴더(`~/stockradar-uploads`)에서도 두 파일을 지운다. 남겨 두면 되돌릴 때 다시 올라간다.

DB만 옛 시점으로 되돌리면 DB와 사진 파일이 어긋난다.

- 그 뒤에 올린 사진은 파일만 남는다. 어디에도 보이지 않고 자동으로 지워지지도 않으며, 5GB 한도에도 세지 않는다.
- 그 뒤에 지워진 사진은 DB에만 있다. 글에서 사진 자리가 비고 앱 로그에 "글에 붙은 사진의 파일이 없습니다"가 남는다. 받아 둔 사진이 있으면 위 명령으로 되돌린다.

## 알려진 한계

- 백엔드 주소로 직접 요청하면서 `X-Real-IP`를 꾸미면 IP 기준 제한을 피할 수 있다. 계정 기준 제한은 그대로 걸린다. 막으려면 Vercel이 비밀 헤더를 붙이고 Caddy가 확인해야 하는데, 공개 저장소의 `vercel.json`에 비밀을 둘 수 없어 보류했다.
- 단일 VM이라 VM이 내려가면 서비스 전체가 멈춘다. DB 백업과 사진도 같은 VM에 있으므로 서버 밖에 복사해 두어야 한다 (6번).
