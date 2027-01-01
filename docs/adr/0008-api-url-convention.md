# 0008. API URL 규칙: `/api/v1` + 자원 이름(복수형) + HTTP 메서드

- 상태: 채택
- 날짜: 2026-12-01
- 관련: #54, 이슈 #1 Step 1 · 4-4

## 맥락
- URL에 동사가 들어가고(`/notification/register`, `/board/delete`, `/comment/insert`), 삭제·수정도 모두 `POST`다.
- 화면(Thymeleaf)과 JSON API가 같은 컨트롤러·접두사에 섞여 있어 어느 것이 API인지 URL만으로 알 수 없다 (`/product/gpu/{slug}`는 화면, `/product/api/gpu/{slug}`는 JSON).
- 같은 자원이 여러 이름으로 불린다: 관심 제품은 `/notification/*`, 관리자 문의는 `/customerInquiryprocessing/api/*`.
- Step 7에서 React로 바꾸면 모든 화면이 JSON API를 쓴다. 그 전에 기준 URL이 필요하다.

## 결정

### 규칙
1. JSON API는 모두 `/api/v1`로 시작한다. 화면 URL과 겹치지 않고, 보안 설정에서 API만 따로 다룰 수 있다 (인증 실패 시 로그인 페이지로 보내지 않고 401 JSON).
2. 경로는 자원 이름(복수형 명사, kebab-case)으로 쓰고, 동작은 HTTP 메서드로 나타낸다: 조회 `GET`, 생성 `POST`, 전체 수정 `PUT`, 일부 수정 `PATCH`, 삭제 `DELETE`.
3. 특정 자원 ID는 경로에(`/boards/{id}`), 검색·페이지는 쿼리에(`?keyword=&page=&size=`) 둔다.
4. 로그인한 회원 자신의 자원은 `/members/me/...`. 다른 회원 ID를 URL에 받지 않는다.
5. 관리자 전용은 `/api/v1/admin/...`로 모아 보안 설정에서 경로로 막는다.
6. 개인정보(전화번호, 이메일)와 토큰은 쿼리 문자열에 넣지 않고 본문으로 받는다 (접근 로그에 남지 않게).
7. 응답은 지금처럼 `ApiResponse<T>`(ADR 0001). 생성은 201, 본문 없는 성공은 200 + `data: null`로 통일한다.
8. 동사가 꼭 필요한 동작(로그인, 인증번호 확인)은 `/auth` 아래 명사로 표현한다 (`/auth/login`, `/auth/sms-codes/verify`).

### 현재 → 목표 대응표
지금 화면을 돌려주는 엔드포인트(폼 전송 후 redirect)도 Step 7에서 JSON이 되므로 함께 적는다. 화면 URL(`/main`, `/board/list` 화면 등)은 React 라우트가 되므로 이 표에 넣지 않는다.

**인증·회원**
| 현재 | 목표 | 비고 |
|---|---|---|
| `POST /auth/login` (폼, redirect) | `POST /api/v1/auth/login` | 성공 시 JWT 쿠키 설정 (ADR 0019부터 세션 쿠키) |
| `POST /auth/refresh` | `POST /api/v1/auth/refresh` | ADR 0019에서 없앰 |
| `GET /auth/logout` | `POST /api/v1/auth/logout` | 상태를 바꾸므로 GET 금지 |
| `GET /main/check` | `GET /api/v1/auth/me` | 로그인 여부와 회원 요약 |
| `GET /customerInquiry/api/check` | (삭제) | `/auth/me`로 대체 |
| `POST /auth/signup` (폼) | `POST /api/v1/members` | 201 |
| `POST /auth/sendCode` | `POST /api/v1/auth/sms-codes` | |
| `POST /auth/checkCode` | `POST /api/v1/auth/sms-codes/verify` | |
| `POST /auth/findIdByPhone` | `POST /api/v1/auth/find-id` | 전화번호는 본문 |
| `POST /password/pwInquiry` | `POST /api/v1/auth/password-reset-requests` | 재설정 메일 발송 |
| `POST /password/resetPw` | `POST /api/v1/auth/password-reset` | 토큰과 새 비밀번호는 본문 |
| `GET /profile` (화면) | `GET /api/v1/members/me` | |
| `POST /profile/update` (폼) | `PATCH /api/v1/members/me` | |

**제품**
| 현재 | 목표 | 비고 |
|---|---|---|
| `GET /product/api/gpu/{slug}` | `GET /api/v1/products?model={slug}` | 판매처별 목록 |

**관심 제품·알림 설정**
| 현재 | 목표 | 비고 |
|---|---|---|
| `POST /notification/register` | `POST /api/v1/members/me/interests` | 본문 `productStoreId`, 201 |
| `GET /notification/read?page=` | `GET /api/v1/members/me/interests?page=` | |
| `POST /notification/delete` | `DELETE /api/v1/members/me/interests/{productStoreId}` | |
| `GET /notification/readSettings` | `GET /api/v1/members/me/notification-settings` | |
| `POST /notification/saveSettings` | `PUT /api/v1/members/me/notification-settings` | |

**게시판·댓글**
| 현재 | 목표 | 비고 |
|---|---|---|
| `GET /board/list?page=` (화면) | `GET /api/v1/boards?page=` | |
| `GET /board/search?keyword=` (화면) | `GET /api/v1/boards?keyword=&page=` | 목록과 합침 |
| `GET /board/detail?boardId=` (화면) | `GET /api/v1/boards/{id}` | 조회수 증가 포함 |
| `POST /board/insert` (폼) | `POST /api/v1/boards` | 201 |
| `POST /board/update?boardId=` (폼) | `PUT /api/v1/boards/{id}` | |
| `POST /board/delete` | `DELETE /api/v1/boards/{id}` | |
| `GET /comment/read?boardId=&page=` | `GET /api/v1/boards/{id}/comments?page=` | |
| `POST /comment/insert` | `POST /api/v1/boards/{id}/comments` | 201 |
| `POST /comment/delete` | `DELETE /api/v1/comments/{id}` | 댓글 ID만으로 식별 |

**고객문의**
| 현재 | 목표 | 비고 |
|---|---|---|
| `POST /customerInquiry/submit` | `POST /api/v1/inquiries` | 201 |
| `GET /customerInquiryprocessing/api/customerInquiryprocessing` | `GET /api/v1/admin/inquiries` | |
| `GET /customerInquiryprocessing/api/detail/{id}` | `GET /api/v1/admin/inquiries/{id}` | |
| `POST /customerInquiryprocessing/process` (폼) | `POST /api/v1/admin/inquiries/{id}/answer` | 처리 제목·내용 |

뉴스(`/news/*`)는 목업이라 넣지 않았다. OAuth2 로그인 경로(`/oauth2/**`, `/login/oauth2/code/*`)는 Spring Security가 정하므로 그대로 둔다.

### 전환 방식 (2026-12-01 결정)
1. **전환 시점**: 지금 JSON 엔드포인트 16개만 먼저 옮기고 화면 JS의 fetch URL을 같이 고친다. 폼·redirect 엔드포인트(로그인, 회원가입, 게시글 작성·수정, 프로필 수정, 문의 처리 등)는 어차피 JSON으로 다시 써야 하므로 Step 7(React)에서 옮긴다.
2. **제품 조회**: `GET /api/v1/products?model={slug}`(검색형). 이후 판매처·가격대 필터를 쿼리로 붙인다. `GET /api/v1/models/{slug}/products`(모델 하위 자원)는 고르지 않았다.
3. **버전 접두사**: `/v1`을 유지한다. 외부 공개 API는 아니지만, 프론트와 배포 시점이 달라질 때 옛 경로를 잠시 함께 둘 수 있다.

전환 결과 (#56): JSON 엔드포인트 16개를 위 표대로 옮겼다 (`/customerInquiry/api/check`는 `/api/v1/auth/me`로 합쳐 15개). 게시글·댓글 삭제의 확인용 비밀번호는 `DELETE` 요청 본문(`{"password": "..."}`)으로 받는다.

## 결과
- URL만 보고 화면인지 API인지, 무슨 동작인지 알 수 있다. 보안 설정이 `/api/**`(JSON, 401)와 화면으로 나뉜다.
- 전환 중에는 옛 URL을 바로 지우고 같은 PR에서 JS를 고친다 (외부 사용자가 없어 호환 기간을 두지 않는다).
- 새 엔드포인트는 이 규칙을 따르고, Swagger(#38)에 그대로 드러난다.
