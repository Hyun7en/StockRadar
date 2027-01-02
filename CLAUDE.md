# CLAUDE.md

StockRadar: PC 부품 판매처별 재고·가격 모음 + 재고 변화 알림 서비스. Spring Boot 4.2(Java 17), MySQL·Redis·Kafka, Python 크롤러(`crawlingServer/`). 화면은 React(`frontend/`), 백엔드는 JSON API만 제공한다 (ADR 0010). Thymeleaf는 알림 메일 템플릿(`templates/email-template/`)에만 남아 있다.
리팩토링 로드맵은 이슈 #1. 지금 진행 단계를 먼저 확인하고 그 범위 안에서 작업한다.

## 명령

```bash
docker compose up -d          # 로컬 MySQL·Redis·Kafka
./gradlew bootTestRun         # 앱 실행 (Discord JDA mock, 토큰 불필요) → http://localhost:8099
./gradlew test                # 테스트 (ProductStoreRepositoryTest는 Testcontainers라 Docker 필요)
./gradlew clean build         # CI와 같은 검증
cd frontend && npm run dev    # React 개발 서버 → http://localhost:5173 (/api 등은 8099로 프록시)
cd frontend && npm run lint && npm test && npm run build   # 프론트 검증 (CI와 같음)
cd frontend && npm run e2e       # 실제 브라우저로 핵심 화면 확인 (앱을 먼저 띄운다, e2e/README.md)
cd frontend && npm run gen:api   # 백엔드 DTO 변경 후: openapi.json → src/api/schema.d.ts (#96)
cd crawlingServer && ruff check && python -m pytest -q tests   # 크롤러 검증 (CI와 같음, 먼저 pip install -r requirements-dev.txt)
```

- 실행에 필요한 환경변수는 `.env.example` 참고 (`cp .env.example .env`). 최소: `DB_USERNAME`, `DB_PASSWORD`, OAuth `*_CLIENT_ID/SECRET`(아무 값이라도).
- 메모리가 작은 환경(WSL 3GB)에서 앱 + 컨테이너 + `./gradlew test`를 동시에 돌리면 OOM으로 강제 종료된다. 테스트 전에는 앱과 컨테이너를 내린다. `pkill -f LocalRunApplication`처럼 자기 명령줄에 걸리는 패턴으로 프로세스를 죽이지 말 것.

## 브랜치

- 기능마다 `develop`에서 브랜치를 딴다 (`main`에서 따지 않는다). 끝나면 `develop`으로 PR → 머지 → 브랜치 삭제. `develop` → `main`은 별도 단계 (머지 후 `v0.x.y` 태그). 자세한 규칙은 ADR 0005.
- 기본 브랜치는 `develop`. `main`·`develop`은 보호 규칙이 걸려 있어 직접 push(fast-forward 포함)가 거부되고, PR + CI(`build`, `frontend`, `e2e`, `crawler`) 통과가 필요하다. 머지 방식은 Merge만.
- 버전 태그와 릴리스 페이지는 Claude가 만든다. `develop` → `main` 머지 커밋에 annotated 태그(`git tag -a v0.x.y`)를 붙여 push하고, 같은 태그로 `gh release create --verify-tag` 릴리스 페이지를 만든다. 노트는 이전 태그 이후 머지된 PR을 새 기능 / 버그 수정 / 문서와 기타 / 알려진 문제로 묶고 PR 번호와 compare 링크를 붙인다 (v0.2.0 릴리스 형식).
- 이슈·PR 생성, 댓글, CI 결과·로그 확인은 Claude가 `gh` CLI로 한다. **머지와 저장소 설정(보호 규칙, 기본 브랜치 등)은 사용자가 한다** — `gh pr merge`는 쓰지 않는다.
- 이 저장소는 Dubutoto/StockRadar의 포크라서, 새 환경에서는 먼저 `gh repo set-default Hyun7en/StockRadar`로 대상을 고정한다 (안 하면 원본 저장소로 이슈·PR이 갈 수 있음).

## 이슈와 PR

- 기능·버그·작업을 시작하기 전에 이슈부터 만든다. `.github/ISSUE_TEMPLATE`의 템플릿(기능 / 버그 / 작업) 형식으로 `gh issue create`하고, 그 번호로 브랜치와 PR을 만든다.
- 로드맵 단계가 끝나거나 develop → main을 반영(태그)할 때는 이슈 #1에 진행 기록 댓글을 남긴다 (PR별 변경, 함께 고친 버그, 로드맵 체크, 알려진 문제).
- 이슈 제목은 `[기능] ...`, `[버그] ...`, `[작업] ...`. 할 일과 완료 조건은 체크박스로, 짧게.
- PR 본문은 `.github/pull_request_template.md` 형식 그대로: `Closes #번호` / 변경 내용 / 먼저 볼 곳 / 확인 체크 / 정한 것과 확신 없는 것 / 참고. 기본 브랜치가 develop이라 develop에 머지되면 이슈가 자동으로 닫힌다.
- 완료 조건이 없거나 모호하면 만들기 전에 묻는다.
- 한 PR에는 한 기능만 담는다. 리팩토링과 기능을 섞지 않고, 크면 서버와 화면처럼 나눈다.
- 요청이나 이슈에 없는 의존성 추가와 스키마 변경은 먼저 묻는다.
- 검수에서 나온 것은 같은 PR에 커밋을 더해 고치고, PR의 "먼저 볼 곳"도 맞춘다. 검수 결과는 PR 댓글로 남긴다.
- 브랜치 이름에 이슈 번호를 넣는다. 예: `feature/23-danawa-crawler`, `fix/24-login-redirect`
- 커밋 메시지는 한국어, `type: 요약` 형식 (`feat`, `fix`, `refactor`, `chore`, `docs`, `test`). 관련 이슈 번호를 붙인다 (예: `(#1)`).

## 코드 규칙

- **예외**: `throw new BusinessException(ErrorCode.XXX[, "메시지"])`만 쓴다. 새 상황이면 `global/exception/ErrorCode`에 고유 코드를 추가한다. `ResponseStatusException`, `RuntimeException` 직접 사용, `catch (Exception e)`로 다른 코드로 바꿔 던지기 금지. 빈 `catch`로 예외를 삼키지 말 것 (최소한 로그).
- **JSON 응답**: `ResponseEntity<ApiResponse<T>>` (`global/response/ApiResponse`). 성공 `ApiResponse.ok(data[, message])`, 실패는 예외로 던지면 `GlobalExceptionHandler`가 `{success:false, message, errorCode}`로 만든다. 프론트 JS는 성공 데이터를 `body.data`에서 읽는다.
- **스키마**: Flyway(`src/main/resources/db/migration`)가 관리, 앱은 `ddl-auto: validate`. 이미 적용된 `V*.sql`은 수정하지 말고 새 버전 파일을 추가한다. 엔티티를 바꾸면 마이그레이션도 같이 바꾸고 `ProductStoreRepositoryTest`(Testcontainers)로 검증.
- **제품 모델**: `product`(모델) 1 ─ N `product_store`(판매처별 URL·재고·현재가) 1 ─ N `price_history`·`stock_history`(바뀔 때만 기록, 1년 보관, ADR 0013). 관심 제품과 알림은 `product_store` 단위 (`productStoreId`).
- **프론트 API 타입**: 손으로 쓰지 않고 생성된 `Schemas['DTO이름']`(`frontend/src/api/client.ts`)을 쓴다. 응답 DTO를 바꾸면 `./gradlew test`(OpenApiSpecTest가 `frontend/openapi.json`을 다시 씀) → `npm run gen:api` → 두 파일을 함께 커밋. null이 올 수 있는 응답 필드는 `@Schema(nullable = true)`를 단다 (없으면 TS에서 non-null로 생성됨).
- **트랜잭션 밖(스케줄러·@Async)에서 지연 로딩 금지**: 필요한 연관은 fetch join으로 조회한다 (예: `NotificationOutboxRepository.findNextSendable`).
- 로그에 이메일·전화번호·토큰 같은 개인정보를 남기지 않는다.

## 구조

```
org.example.stockradar
├── config/            Security, Redis, Kafka, JDA 등
├── global/            exception(BusinessException, ErrorCode, GlobalExceptionHandler), response(ApiResponse), security
└── feature/
    ├── auth/          회원, 로그인(Redis 세션, ADR 0019), OAuth2, SMS 인증
    ├── crawl/         크롤러 결과(Kafka) 수신·저장 입구만 (ADR 0012)
    ├── product/       제품 도메인: 엔티티(Product, ProductStore, PriceHistory 등), 재고 변화 감지·스케줄러, 제품 API(TrackedModel). 화면은 frontend/src/pages/Product*
    ├── notification/  관심 제품, 알림 설정, 채널별 Kafka 토픽으로 발송·이력 기록
    ├── board/         게시판·댓글
    ├── inquiry/       고객문의 접수와 관리자 답변
    ├── news/          테크 뉴스: 기사 링크와 직접 쓴 소개만 (ADR 0028)
    ├── admin/         여러 기능에 걸친 관리자 API만 (처리할 문의·신고 수). 기능별 관리자 API는 각 기능 폴더에 둔다
    └── demo/          공개 서버(예시 데이터)에서만 켜지는 자동 정리 (app.demo.enabled, ADR 0020)

frontend/src                React (ADR 0010)
├── api/               client.ts(공통 api(): ApiResponse.data 꺼내기, 실패는 ApiError), 영역별 조회 훅
├── components/        Layout(메뉴) 등 공통
└── pages/             화면
```

## 검증

- 변경 후 `./gradlew clean build`가 통과해야 한다. 버그 수정은 재현 테스트를 먼저 쓴다. 테스트로 재현하기 어려우면(화면 모양, 설정, 외부 서비스) 고치기 전과 후를 어떻게 확인했는지 PR에 적는다.
- 화면을 바꿨으면 프론트 검증(lint·test·build)에 더해 `bootTestRun` + `npm run dev`로 띄워 실제 페이지를 확인한다 (JS 오류, 실패한 요청, 링크).
- 완료 보고와 PR에는 실행한 명령과 결과를 적는다. 로컬에서 못 돌린 것은 CI 결과로 확인하고, 확인 전에는 완료라고 하지 않는다.
- 테스트를 통과시키려고 테스트를 삭제·스킵·완화하지 않는다. 테스트가 틀렸다고 판단되면 고치기 전에 이유를 먼저 말한다.

## 결정 기록

설계 결정은 `docs/adr/`에 남긴다 (`0000-template.md` 형식). 큰 방향을 바꾸는 작업 전에는 관련 ADR을 읽는다.
