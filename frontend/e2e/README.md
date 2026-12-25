# 브라우저 테스트

실제 백엔드(MySQL·Redis·Kafka 포함)와 배포용 빌드를 띄우고 핵심 화면을 확인한다. CI의 `e2e` job과 같은 순서다.
메일·문자·디스코드로는 보내지 않는다 (`bootTestRun`이 대신 막는다).

```bash
docker compose up -d
./gradlew bootTestRun                 # 다른 터미널에서. 환경변수는 .env.example
cd frontend
npx playwright install chromium       # 처음 한 번 (리눅스에서 라이브러리가 없으면 --with-deps)
e2e/seed.sh                           # 테스트 회원과 관리자(fixtures.ts), 상품 한 개를 만든다
npm run e2e
```

- JS 오류, 콘솔 오류, 4xx·5xx 응답이 하나라도 있으면 실패한다 (`fixtures.ts`).
- CI에서 실패하면 실행 화면의 Artifacts에서 `e2e-report`를 받아 캡처와 실행 기록을 본다.
- 사진을 올리는 테스트가 한 번에 두 장을 쓰므로(회원마다 1시간 20번), 같은 이유로 1시간에 10번까지다.
- 비회원 글을 쓰는 테스트가 둘이라 도배 제한(같은 IP에서 비회원 글 1시간 5개)에 걸리므로, 로컬에서는 1시간에 2번까지 다시 돌릴 수 있다.
