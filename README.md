# StockRadar

![Code Size](https://img.shields.io/github/languages/code-size/Hyun7en/StockRadar)
![Repo Size](https://img.shields.io/github/repo-size/Hyun7en/StockRadar)

PC 부품(그래픽카드 등)의 판매처별 재고와 가격을 모아 보여 주고, 관심상품의 재고가 바뀌면 이메일·SMS·Discord로 알려 주는 서비스입니다.

## 프로젝트 이력

- **원본**: 신세계 I&C 팀 프로젝트, 3인, 2025.02.20 ~ 2025.03.25 ([README_LEGACY.md](README_LEGACY.md))
- **내 담당**: Kafka·Docker 알림 시스템, 커뮤니티(게시판·댓글). 2025년 커밋 중 내 커밋 107개 / 전체 202개 (머지 커밋 제외)
- **수료 후**: 혼자 리팩토링 중. 진행 상황과 로드맵은 [이슈 #1](https://github.com/Hyun7en/StockRadar/issues/1)

### 수료 후 단독 리팩토링

| 문제 | 해결 | PR |
|---|---|---|
| DB 비밀번호·OAuth secret·메일/SMS 키·JWT 키가 설정 파일과 코드에 하드코딩 | 전부 환경변수로 옮기고 `.env.example` 제공, JWT 키는 32바이트 미만이면 기동 실패 | [#5](https://github.com/Hyun7en/StockRadar/pull/5) ([28cd694](https://github.com/Hyun7en/StockRadar/commit/28cd694)) |
| 예외 클래스·응답 형식이 제각각이고 `catch (Exception)`이 DB 장애를 404로 바꿔 던짐 | `BusinessException(ErrorCode)` 하나와 `ApiResponse<T>` 응답으로 통일 | [#10](https://github.com/Hyun7en/StockRadar/pull/10) ([0d5534c](https://github.com/Hyun7en/StockRadar/commit/0d5534c)) |
| Kafka 알림 Consumer가 예외를 로그만 남기고 삼켜 실패한 알림이 사라짐 | 1초 간격 3회 재시도 후 DLQ, 역직렬화 실패 메시지도 원본 그대로 DLQ | [#52](https://github.com/Hyun7en/StockRadar/pull/52) |
| 채널별 발송이 메모리 `BlockingQueue`라 서버 재시작 시 대기 중인 알림 유실 | 이메일·SMS·Discord 채널별 Kafka 토픽과 채널별 DLQ로 전환 | [#57](https://github.com/Hyun7en/StockRadar/pull/57) |
| Thymeleaf·jQuery 화면과 API가 한 서버에 섞여 있음 | React·TypeScript로 화면을 옮기고 백엔드는 JSON API만 제공 | [#69](https://github.com/Hyun7en/StockRadar/pull/69) ~ [#77](https://github.com/Hyun7en/StockRadar/pull/77) |
| Spring Boot 3.4 OSS 지원 종료 | Spring Boot 4.2(Security 7, Jackson 3), jjwt·JDA·Gradle 함께 업그레이드 | [#94](https://github.com/Hyun7en/StockRadar/pull/94) |

과거 커밋에 노출됐던 키는 모두 폐기·재발급했고 비밀값은 환경변수로 옮겼습니다.

## 구성

```
[브라우저] ── React (frontend/)
     │           /api, /oauth2 요청은 같은 주소로 보내고 프록시가 백엔드로 넘김 (ADR 0010)
     └──────── Spring Boot 4.2 (REST API, 인증)
                 ├── MySQL 8.4    상품·판매처·회원·게시판 (스키마는 Flyway)
                 ├── Redis        세션, 인증번호, rate limit
                 ├── Kafka        크롤링 결과 (crawl-results), 알림 (notification-email / -sms / -discord)
                 └── 외부 서비스  Gmail SMTP, CoolSMS, Discord 봇, OAuth2(네이버·구글·디스코드)

[크롤러 (crawlingServer, Python)] ── 컴퓨존·아이코다 수집 → Kafka(crawl-results) → Spring Boot가 저장
```

상품 데이터 모델은 `product`(판매처와 무관한 모델) 1 ─ N `product_store`(판매처별 URL·재고·현재가) 1 ─ N `price_history`입니다. 배경은 [ADR 0002](docs/adr/0002-product-store-model.md)에 있습니다.

| 영역 | 기술 |
|---|---|
| 백엔드 | Java 17, Spring Boot 4.2, Spring Security 7, JPA(Hibernate 7), Flyway, Jackson 3 |
| 인프라 | MySQL 8.4, Redis 7, Kafka 3.8 |
| 화면 | React, TypeScript, Vite, React Router, TanStack Query, Tailwind |
| 크롤러 | Python 3, aiohttp, aiokafka, beautifulsoup4 |
| 테스트 | JUnit 5, Mockito, MockMvc, Testcontainers, Vitest, Testing Library |

| 폴더·파일 | 내용 |
|---|---|
| `src/`, `build.gradle` | 백엔드 (Spring Boot). 저장소 최상위가 백엔드 프로젝트입니다. 패키지 구조는 [CLAUDE.md의 구조](CLAUDE.md#구조) |
| `frontend/` | 화면 (React). 배포는 Vercel |
| `crawlingServer/` | 크롤러 (Python). 공개 서버에서는 크롤링 대신 예시 데이터(`demo.py`)를 보냅니다 |
| `deploy/` | 운영 서버용 파일: 백엔드 HTTPS(`Caddyfile`), DB 백업·복원 스크립트 |
| `docs/` | 설계 결정(`adr/`), 배포 안내(`deploy.md`) |
| `docker-compose.yml` | 로컬 개발용 MySQL·Redis·Kafka |
| `docker-compose.prod.yml` | 운영 서버 전체: 앱, MySQL·Redis·Kafka, 예시 데이터, DB 백업, Caddy |

## 로컬 실행

필요한 것: JDK 17, Docker (Docker Compose 포함)

### 1. 환경변수 파일 만들기

```bash
cp .env.example .env
```

최소한 아래 값은 채워야 앱이 뜹니다.

| 키 | 설명 |
|---|---|
| `DB_USERNAME`, `DB_PASSWORD` | 로컬 MySQL 계정. 아래 docker compose가 같은 값으로 계정을 만듭니다 |
| `NAVER_*`, `GOOGLE_*`, `DISCORD_CLIENT_*` | OAuth 로그인을 안 쓰더라도 빈 값이면 기동 실패. 아무 문자열이나 넣어도 됨 |

메일·SMS·Discord 봇 키가 없으면 해당 알림 발송만 실패하고 앱은 동작합니다.

### 2. MySQL·Redis·Kafka 띄우기

```bash
docker compose up -d
```

3306 포트를 이미 다른 MySQL이 쓰고 있다면 `.env`에 `MYSQL_PORT=3307`처럼 지정하고, 앱 실행 시 접속 주소도 바꿔 주세요.

```bash
export SPRING_DATASOURCE_URL='jdbc:mysql://localhost:3307/stockradar?serverTimezone=Asia/Seoul&characterEncoding=UTF-8&useSSL=false&allowPublicKeyRetrieval=true'
```

### 3. 앱 실행

```bash
./gradlew bootTestRun   # Discord 봇 토큰 없이 실행 (JDA를 mock으로 바꾼 로컬 실행기)
./gradlew bootRun       # 실제 Discord 봇 토큰(DISCORD_BOT_TOKEN)이 있을 때
```

- 주소: http://localhost:8099 (JSON API만 제공. 화면은 4번의 프론트에서 봅니다)
- API 문서(Swagger UI): http://localhost:8099/swagger-ui.html — local 프로필에서만 켜짐. 인증이 필요한 API는 같은 브라우저에서 로그인한 뒤 "Try it out"
- 프로필은 기본 `local`입니다. 운영은 OS 환경변수 `SPRING_PROFILES_ACTIVE=prod`로 지정합니다.
- 처음 실행하면 Flyway가 빈 DB에 스키마(`V1__init.sql`)를 만듭니다. 상품은 크롤러가 넣기 전까지 비어 있습니다.
- `bootTestRun`은 테스트 클래스패스의 `src/test/java/localrun/LocalRunApplication.java`를 실행합니다. 운영 빌드에는 포함되지 않습니다.

### 4. 프론트 실행 (React)

```bash
cd frontend
npm install
npm run dev   # http://localhost:5173
```

- 개발 서버가 `/api`, `/oauth2`, `/login/oauth2` 요청을 백엔드(기본 http://localhost:8099, `BACKEND_URL`로 변경)로 넘깁니다. 그래서 백엔드(3번)를 먼저 띄워 두어야 합니다.

> 메모리가 4GB 이하인 환경(WSL 등)에서는 앱, docker compose, `./gradlew test`(Testcontainers MySQL을 또 띄움)를 동시에 돌리면 프로세스가 강제 종료될 수 있습니다. 테스트를 돌릴 때는 앱과 compose를 내려 주세요.

## 테스트

```bash
./gradlew test
```

- 대부분 단위 테스트와 MockMvc 테스트입니다.
- `ProductStoreRepositoryTest`는 Testcontainers로 MySQL 8.4를 띄워 Flyway 마이그레이션 → `ddl-auto: validate` → 쿼리까지 확인하므로 Docker가 필요합니다.
- 프론트: `cd frontend && npm run lint && npm test && npm run build`
- CI(GitHub Actions)는 `main`·`develop`의 push와 PR에서 `./gradlew clean build`(테스트 포함), 프론트 lint·테스트·빌드, 크롤러 테스트를 실행합니다.

## 프론트 API 타입 (OpenAPI 생성)

프론트의 API 응답·요청 타입은 백엔드 DTO에서 자동 생성합니다. 백엔드 DTO를 바꿨으면:

```bash
./gradlew test --tests '*OpenApiSpecTest'   # frontend/openapi.json 갱신 (./gradlew build에도 포함)
cd frontend && npm run gen:api              # openapi.json → src/api/schema.d.ts
```

두 파일을 함께 커밋합니다. 프론트 코드는 `Schemas['ProductResponseDto']`처럼 생성된 타입을 씁니다 (`src/api/client.ts`). 필드가 바뀌면 `npm run build`에서 타입 오류가 나고, CI는 커밋된 두 파일이 코드와 다르면 실패합니다.

## DB 스키마 (Flyway)

- 스키마는 `src/main/resources/db/migration`의 Flyway 파일이 관리하고, 앱은 `ddl-auto: validate`로 엔티티와 스키마가 맞는지만 확인합니다. 어긋나면 기동이 실패합니다.
- 스키마를 바꿀 때는 이미 적용된 파일(`V1__init.sql` 등)을 고치지 말고 새 버전 파일을 추가합니다. 예: `V2__add_xxx.sql`
- 배경: [ADR 0003](docs/adr/0003-flyway-validate.md)

## 크롤러

```bash
cd crawlingServer
cp .env.example .env          # CRAWLER_KAFKA_BOOTSTRAP_SERVERS (기본 localhost:9092)
pip install -r requirements.txt
python coroutine.py           # 컴퓨존·아이코다에서 추적 모델 수집 → Kafka 전송 (1회 실행, 앱이 켜져 있어야 저장됨)
python demo.py                # 판매처에 접속하지 않고 예시 상품을 1분마다 전송 (공개 서버와 같음, Ctrl+C로 종료)
pip install -r requirements-dev.txt && python -m pytest tests   # 테스트
```

- 수집 대상은 컴퓨존·아이코다 그래픽카드이고, 추적 모델은 `targets.py`에 있습니다 (RTX 5050~5090과 3050, RX 7600·9060 XT·9070·9070 XT, 모두 12개). 대상 선정 이유는 [ADR 0006](docs/adr/0006-crawl-targets.md)과 [ADR 0026](docs/adr/0026-twelve-tracked-models.md)에 있습니다.
- 목록을 받는 방법과 파싱은 `compuzone.py`, Kafka 메시지 형식은 `messages.py`에 있습니다. 요청 사이에는 3초 간격을 둡니다.
- 크롤러는 DB에 직접 쓰지 않습니다. Spring Boot의 `CrawlResultConsumer` → `CrawlIngestService`가 저장하고, 저장 직후 `StockChangeService`가 재고 변화를 감지해 알립니다. 보낼 알림은 DB(`notification_outbox`)에 먼저 적고 `NotificationOutboxPublisher`가 5초마다 Kafka에 발행합니다. 발행에 실패하면 다음 회차에 다시 보냅니다.
- 공개 서버는 실제 크롤러를 돌리지 않고 `demo.py`의 예시 데이터로 운영합니다. 이유는 [ADR 0020](docs/adr/0020-public-demo-data.md)에 있습니다.
- 품절 상품은 가격이 표시되지 않아, 재고만 0으로 바꾸고 직전 가격을 유지합니다.
- 품절 표시도 가격도 없으면 품절로 보지 않고 결과를 보내지 않습니다. 화면 구조가 바뀌었을 때 모든 상품이 품절로 저장되지 않게 하려는 것이고, 로그에 경고가 남습니다.

## 브랜치 규칙

기능마다 `develop`에서 브랜치를 따고, 끝나면 `develop`으로 PR을 열어 머지한 뒤 브랜치를 지웁니다. `develop`은 모아서 `main`으로 반영합니다. ([ADR 0005](docs/adr/0005-branch-strategy.md))

## 문서

- [CLAUDE.md](CLAUDE.md): 이 저장소에서 작업할 때 지키는 규칙 (Claude Code용이지만 사람에게도 유효)
- [docs/features.md](docs/features.md): 화면별 기능과 권한
- [docs/erd.md](docs/erd.md): 테이블 관계
- [docs/troubleshooting.md](docs/troubleshooting.md): 해결한 문제와 선택의 이유
- [docs/adr](docs/adr): 주요 설계 결정 기록
- [docs/deploy.md](docs/deploy.md): 운영 배포 (Vercel + VM 한 대의 docker compose)
