# 0005. 브랜치 전략: 간소화한 Git Flow (기능 브랜치 → develop → main)

- 상태: 채택
- 날짜: 2026-11-30 (같은 날 기본 브랜치·보호 규칙·태그 규칙 추가, 2026-12-01 릴리스 페이지 규칙 추가)

## 맥락
작업이 main에 직접 쌓이면 검증되지 않은 변경이 바로 기준 브랜치가 된다. 또 CI 테스트가 실패한 상태로 PR이 머지된 일이 있었고(#16~#18), Dependabot 보안 업데이트는 설정(`target-branch`)과 관계없이 기본 브랜치로만 PR을 연다.

## 결정

### 흐름
Git Flow에서 `release/*`를 뺀 형태를 쓴다.

1. 기능마다 `develop`에서 브랜치를 딴다. 이름은 종류 접두사를 붙인다: `feature/`, `fix/`, `refactor/`, `chore/`, `docs/`
2. 기능이 끝나면 `develop`으로 PR을 열어 머지하고 기능 브랜치는 삭제한다.
3. `develop`이 어느 정도 모이면 `develop` → `main` PR로 반영하고 버전 태그와 릴리스 페이지를 만든다.
4. 긴급 수정은 `main`에서 `hotfix/*`를 따서 `main`으로 PR을 열고, 머지 후 `main` → `develop` PR로 되돌려 반영한다.

### 기본 브랜치: `develop`
- 새 PR의 기본 base가 `develop`이라 흐름과 맞는다.
- Dependabot이 `develop`의 `.github/dependabot.yml`을 읽고, 보안 업데이트 PR도 `develop`으로 온다.
- `develop` → `main` PR은 base를 `main`으로 직접 골라야 한다: `https://github.com/Hyun7en/StockRadar/compare/main...develop`
- `main`에 머지 커밋이 push되면 GitHub가 "main had recent pushes — Compare & pull request" 배너를 띄운다. 코드 차이가 없으면 무시한다.

### 브랜치 보호 (Ruleset `protect-main-develop`, 대상 `main`·`develop`)
| 규칙 | 설정 |
|---|---|
| 삭제 금지, force push 금지 | 켬 |
| PR 필수 | 승인 0명(1인 작업), 머지 방식은 **Merge만**, 코멘트 해결 필수 |
| 상태 체크 필수 | GitHub Actions `build`, `frontend`, `e2e`, `crawler` (2026-12-28 전에는 `build`만, #303) |
| Bypass | 없음 (관리자도 규칙을 따른다) |

머지 방식을 Merge로 통일하는 이유: squash/rebase는 커밋 해시를 바꿔서, `develop` → `main` PR에 이미 반영된 커밋이 다시 나타난다.

### 버전 태그
- `develop` → `main` 머지 후 `main`의 머지 커밋에 annotated 태그 `vMAJOR.MINOR.PATCH`를 붙인다. 태그는 Claude가 붙여 push한다.
- 리팩토링 로드맵(이슈 #1) 진행 중에는 `0.x`를 쓴다. `v0.1.0`(2026-11-30)부터 시작했다.
- 기능 단계(Step)가 끝나면 MINOR, 버그 수정만 있으면 PATCH를 올린다.

### 릴리스 페이지
- 태그를 붙일 때마다 같은 태그로 GitHub 릴리스 페이지를 만든다 (`gh release create <태그> --verify-tag`).
- 노트는 이전 태그 이후 머지된 PR을 새 기능 / 버그 수정 / 문서와 기타 / 알려진 문제로 묶고, PR 번호와 이전 태그와의 compare 링크를 붙인다.
- 태그만으로는 버전에 무엇이 들어갔는지 알기 어려워서, 버전별 변경을 한눈에 보기 위해 둔다.

## 결과
- `main`·`develop`의 모든 변경이 PR과 CI를 거친다. CI가 실패하면 머지할 수 없다.
- 새 브랜치는 항상 최신 `develop` 기준이어야 한다. `main` 기준으로 따면 diff에 이미 `develop`에 있는 변경이 섞인다.
- 보호 규칙 때문에 브랜치를 맞출 때도 직접 push(fast-forward 포함)는 할 수 없고 PR로 해야 한다.
- 1인 작업이라 `develop`과 `main`을 나눈 실익은 크지 않지만, 배포 단계가 생기면 `main` = 배포 버전으로 의미가 분명해진다.
