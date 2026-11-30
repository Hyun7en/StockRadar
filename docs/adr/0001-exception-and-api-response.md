# 0001. 예외는 BusinessException 하나로, JSON 응답은 ApiResponse로 통일한다

- 상태: 채택
- 날짜: 2026-11-16
- 관련: 이슈 #1 (Step 6 ⑥⑩), PR #10

## 맥락
예외를 던지는 방식이 5가지(정적 factory 클래스 6개, `CustomException` 직접 생성, `ResponseStatusException`, 일반 `RuntimeException`, 컨트롤러에서 문자열로 401 반환)로 섞여 있었다. JSON 응답 타입도 `String`, `Map`, `?`, DTO가 섞였고, 일부 DTO는 `status`·`message` 같은 응답 형식 필드와 데이터 필드를 한 클래스에 담았다. `catch (Exception)`이 DB 장애 같은 오류까지 404로 바꾸는 곳도 있었다.

## 결정
- 의도적으로 던지는 예외는 `BusinessException(ErrorCode[, message])` 하나만 쓴다. HTTP 상태와 고유 코드는 `ErrorCode`가 정한다.
- JSON 엔드포인트는 `ResponseEntity<ApiResponse<T>>`를 반환한다. 형식은 `{ success, data, message, errorCode }`.
- `GlobalExceptionHandler`가 `BusinessException`, 검증 실패(400), 잘못된 본문·파라미터 타입(400), 없는 경로(404), 그 밖의 예외(500, 내부 메시지 비노출)를 같은 형식으로 응답한다.
- 다른 코드로 바꿔 던지는 `catch (Exception)`은 쓰지 않는다. 예상 못 한 예외는 핸들러의 500으로 보낸다.

## 결과
- 클라이언트는 상태 코드와 `errorCode`만 보면 된다. 프론트 JS는 성공 데이터를 `body.data`에서 읽는다.
- 새 오류 상황마다 `ErrorCode`에 고유 코드를 추가해야 한다.
- Thymeleaf 화면 핸들러에서 난 예외도 JSON으로 응답한다 (에러 페이지 분리는 React 전환 때 다룬다).
