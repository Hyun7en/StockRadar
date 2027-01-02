# 0035. 자동 검사는 실제로 어긋났던 규칙만 넣는다

- 상태: 채택
- 날짜: 2027-01-02
- 관련: #419, #414, #415, #406

## 맥락
v0.15.0 뒤에 코드를 점검하면서 `@Data`, `System.out`, 프로젝트 규칙 밖의 예외를 사람이 찾아 고쳤다. 자동 검사는 계층 규칙(ArchUnit)과 화면 코드(oxlint)에만 있어, 같은 것이 다시 들어와도 리뷰에서 놓치면 그대로 남는다.

## 결정
- **자바는 Checkstyle, 파이썬은 ruff를 쓴다.** Checkstyle은 Gradle에 기본으로 들어 있는 플러그인이고, ruff는 설치할 것이 하나뿐이고 빠르다.
- **규칙은 이 프로젝트에서 실제로 어긋났거나 CLAUDE.md에 적힌 것만 넣는다.** Google이나 Sun 규칙 묶음, 들여쓰기, 줄 길이, 이름, 포매터는 넣지 않는다. 한꺼번에 걸리는 것이 많으면 꺼 버리게 되고, 모양만 바꾼 줄이 기록을 덮는다.
- 자바(`config/checkstyle/checkstyle.xml`): 쓰지 않는 import, `*` import, 빈 `catch`, `System.out`·`System.err`, `new RuntimeException(`, `ResponseStatusException`, `@Data`.
  - `*` import는 `jakarta.persistence`, `lombok`, `org.springframework.web.bind.annotation`만 허용한다. 어노테이션 묶음이라 어디서 왔는지 헷갈리지 않고, 이미 39곳에서 쓴다.
  - `import lombok.*`를 허용하므로 `@Data`는 import가 아니라 어노테이션을 찾아 막는다.
  - 빈 `catch`는 주석만 있어도 막는다. 최소한 로그를 남긴다.
  - `src/main`만 본다.
- 파이썬(`crawlingServer/ruff.toml`): `E4`, `E7`, `E9`, `F` (문법 오류, 쓰지 않는 import와 변수, 없는 이름). ruff의 기본 규칙은 버전이 오르며 넓어지므로, 올려도 규칙이 넓어지지 않게 적어서 고정했다.
- SpotBugs, Error Prone은 넣지 않는다. 지금 막으려는 것은 위 규칙으로 충분하다.

## 결과
- 어기면 `./gradlew clean build`(CI `build`)나 `ruff check`(CI `crawler`)가 실패한다. 오류 문구에 대신 쓸 것이 나온다.
- 빌드와 개발에만 쓴다. 앱과 크롤러의 실행 이미지에는 들어가지 않는다.
- Checkstyle은 12.3.1에 고정한다. 13부터는 JDK 21이 필요해, 자바를 올릴 때 함께 올린다.
- 규칙을 더할 때는 실제로 어긋난 일이 있었는지 먼저 보고, 지금 코드가 통과하는 상태로 넣는다.
