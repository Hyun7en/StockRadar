# 0010. 화면을 React로 분리: 같은 사이트 프록시, 저장소 안 frontend/, 영역별 전환

- 상태: 채택 (JWT 쿠키와 401 뒤의 토큰 갱신은 ADR 0019로, 디자인은 ADR 0025로 대체)
- 날짜: 2026-12-02
- 관련: #60 ~ #68, ADR 0008, 이슈 #1 Step 7

## 맥락
화면은 Thymeleaf 템플릿 22개와 Porto 템플릿 기반 jQuery·Axios 스크립트다. 로드맵 Step 7에서 React로 분리한다.
- JSON API 15개는 #56에서 `/api/v1`로 옮겼다. 로그인·회원가입·게시판·프로필 등 16개쯤은 아직 폼 제출 후 리다이렉트 방식이다.
- 인증은 JWT를 HttpOnly 쿠키(`ACCESS_TOKEN`, `SESSION_ID`)로 주고받는다. CSRF 토큰 없이 SameSite=Lax로 교차 사이트 요청을 막는다.
- 개발은 혼자 한다. 백엔드 배포처는 아직 정하지 않았다.

## 결정
- **같은 사이트로 묶는다.** 브라우저는 프론트 주소 하나만 본다. 프론트 서버가 `/api/**`, `/oauth2/**`, `/login/oauth2/**`를 백엔드로 넘긴다 (개발: Vite 프록시, 배포: Vercel rewrites).
  - CORS 설정이 필요 없고, 쿠키(SameSite=Lax)와 보안 설정을 그대로 쓴다.
  - 고르지 않은 대안 1. 도메인을 나누고 CORS(credentials)를 연다. 쿠키를 SameSite=None으로 바꿔야 하고, 그러면 CSRF 토큰을 새로 붙여야 한다.
  - 고르지 않은 대안 2. Spring이 빌드된 React를 서빙한다. 배포는 하나로 줄지만 로드맵의 Vercel 배포와 다르다.
- **이 저장소의 `frontend/` 폴더에 둔다.** API 변경과 그 API를 쓰는 화면을 한 PR에서 같이 바꾸고, CI도 한곳에서 돈다.
- **기술 스택**
  - Vite, React, TypeScript, React Router, TanStack Query(서버 데이터 조회·캐시), Tailwind CSS, Vitest + Testing Library.
  - API 호출은 공통 함수 `api()`(`frontend/src/api/client.ts`) 하나로 한다.
    - 성공하면 `ApiResponse.data`를 돌려주고, 실패하면 `ApiError(status, errorCode, message)`를 던진다.
    - 401이면 `/api/v1/auth/refresh`로 한 번 갱신하고 다시 요청한다. 기존 화면의 28분 주기 갱신을 대신한다.
    - 단 `/api/v1/auth/me`는 ACCESS_TOKEN이 만료돼도 401이 아니라 GUEST로 답한다. 그래서 GUEST를 받으면 갱신을 한 번 시도하고, 성공하면 다시 묻는다 (`fetchMe`). 진짜 비로그인은 갱신이 401로 끝난다.
- **영역별로 옮긴다.** PR 하나에 세 가지를 같이 담는다. 이렇게 하면 옮기는 동안에도 기존 앱(8099)은 그대로 동작한다.
  - 그 영역의 폼 엔드포인트를 JSON API로 전환 (ADR 0008 규칙)
  - React 화면
  - 해당 Thymeleaf 화면 삭제
- **순서**: 제품(#61) → 로그인·회원가입(#62) → 관심 제품·알림 설정(#63) → 게시판(#64) → 프로필·고객문의·관리자(#65) → 아이디 찾기·비밀번호 재설정(#66) → 소셜 로그인(#67) → Thymeleaf 제거(#68).
  - 로드맵은 로그인부터였지만 제품을 먼저 한다. API가 이미 있어서 백엔드 변경 없이 프론트 세팅을 검증할 수 있다.
- **디자인**: Figma 단계 없이 기존 화면 구성을 단순하게 옮긴다. (ADR 0025에서 디자인 방향을 정함)
- **뉴스 화면**(목업 데이터)은 옮기지 않고 지운다. 소개·개인정보처리방침은 정적 페이지로 옮긴다.

## 결과
- 화면 코드가 Java 템플릿에서 빠지면서, 백엔드는 JSON API와 인증만 맡는다.
- 옮기는 동안 화면이 두 곳(React 5173, Thymeleaf 8099)에 나뉜다. React에 아직 없는 메뉴는 "준비 중" 안내로 보인다.
- #68에서 전환을 마쳤다. 백엔드에는 화면 컨트롤러와 `static/`이 없고, 인증이 없는 요청은 로그인 화면으로 보내는 대신 401을 받는다. Thymeleaf는 알림 메일 템플릿 렌더링에만 쓴다.
- 배포할 때 프론트 호스팅이 프록시를 지원해야 한다 (Vercel rewrites 등). 다른 도메인에 따로 띄우는 순간 위 대안 1의 작업이 필요해진다.
- OAuth2 로그인 후 이동 주소(성공·실패)와 비밀번호 재설정 메일 링크는 프론트 주소(`app.frontend-url`)로 보낸다 (#66, #67).
- CI는 백엔드 빌드에 더해 프론트 lint·테스트·빌드를 돈다.
- 배포 전 확인: 프록시를 거치면 백엔드가 보는 `request.getRemoteAddr()`가 프록시 주소가 된다. IP 기준 rate limit(SMS 발송·아이디 찾기·비밀번호 재설정)이 모든 사용자를 한 IP로 세지 않도록, 믿을 프록시의 `X-Forwarded-For`를 쓰게 설정해야 한다. → #91에서 Vercel의 `x-real-ip`를 Caddy가 `X-Forwarded-For`로 넘기게 했다 ([docs/deploy.md](../deploy.md)).
- 배포 전 확인: 소셜 로그인 콜백(`/login/oauth2/code/*`)도 프론트 도메인으로 받아 프록시해야 로그인 쿠키가 프론트 도메인에 붙는다. prod의 `DOMAIN`(redirect-uri)을 프론트 도메인으로 두고, 각 OAuth 콘솔의 redirect URI도 같게 맞춘다. 로컬은 Vite 프록시가 Host를 백엔드로 바꿔 콜백이 `localhost:8099`로 오지만, 쿠키는 포트를 가리지 않아 5173에서도 그대로 쓰인다.
