# 0005. 기능 브랜치 → develop → main 순서로 반영한다

- 상태: 채택
- 날짜: 2026-11-30

## 맥락
작업이 main에 직접 쌓이면 검증되지 않은 변경이 바로 기준 브랜치가 된다.

## 결정
1. 기능마다 `develop`에서 브랜치를 딴다 (예: `refactor/db-redesign`, `chore/cleanup-dead-code`).
2. 기능이 끝나면 `develop`으로 PR을 열어 머지하고 기능 브랜치는 삭제한다.
3. `develop`이 어느 정도 모이면 `develop` → `main`으로 반영해 main을 최신화한다.

## 결과
- 새 브랜치는 항상 최신 `develop` 기준이어야 한다. main 기준으로 따면 diff에 이미 develop에 있는 변경이 섞인다.
- CI와 Dependabot은 `develop`도 대상으로 한다.
