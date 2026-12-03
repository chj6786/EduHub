# EduHub 운영 런북 (스테이징 백엔드·프론트)

Claude 없이 팀원이 그대로 따라 할 수 있게 쓴 문서다. 비밀 값은 이 문서에 쓰지 않는다. 위치만 적는다.
프론트(화면) 배포·롤백은 4절, 백엔드 배포·롤백은 2~3절이다. 화면은 nginx가, `/api`는 백엔드가 맡으므로 둘은 따로 배포한다.

## 0. 증상 -> 어디로 갈까

| 증상 | 가는 곳 |
| --- | --- |
| 로컬에서 빌드·테스트가 깨진다 | 1절 |
| main에 병합했는데 스테이징에 반영해야 한다 | 2절 |
| 배포 후 `/api/health`가 UP이 아니거나 목록이 안 뜬다 | 3절(롤백) |
| 배포가 승인 대기에서 멈췄다 | 2절, 6절(승인자) |
| 배포 잡이 시작도 안 한다(대기 중) | 부록의 runner 확인, 6절 |
| 운영 중 급한 버그를 빨리 고쳐야 한다 | 5절 |
| 프론트를 배포해야 한다 | 4절 ① |
| 배포 후 화면이 깨졌다, 로그인·신청이 안 된다, 콘솔에 `remoteEntry` 오류가 보인다 | 4절 ②③(프론트 롤백) |
| 화면은 뜨는데 `/api` 호출이 502다 | 백엔드가 꺼진 것이다. 3절 C의 예약 작업 상태 확인, 6절 |
| 화면 롤백 뒤에도 같은 문제가 반복된다 | 4절 ④ |
| 누구에게 물어야 할지 모르겠다 | 6절 |

## 1. 로컬 빌드와 테스트

- 언제/누가: PR 올리기 전, 개발자 본인.
- 어디서: 저장소 루트의 `.env`가 있는 개발 PC. (`.env` 위치와 변수 이름은 `.env.example` 참고. 값은 개발자가 직접 채운다.)
- 명령(Git Bash 또는 PowerShell, `backend/`에서):
  ```
  ./gradlew build          # 컴파일 + 테스트 + spotlessCheck
  ./gradlew spotlessApply  # 포맷 자동 정리
  ./gradlew test --tests "*XxxTest*"   # 일부 테스트만
  ```
- 프론트(PowerShell, `frontend/`에서):
  ```
  cd frontend
  npm ci                 # 처음 한 번, lock이 바뀐 뒤
  npm test               # 세 앱과 공통 패키지 테스트
  npm run format:check   # 실패하면 npm run format
  npm run build          # 세 앱(course-mfe, enrollment-mfe, shell) 빌드
  ```
  개발 실행은 터미널 세 개에서 `npm run dev:course`, `npm run dev:enrollment`, `npm run dev:shell`을 각각 띄우고 http://localhost:3000 으로 연다. remote(3001, 3002)가 꺼져 있으면 그 화면 자리에만 오류 안내가 뜬다. 백엔드(8080)는 `backend/`에서 `./gradlew bootRun`.
- 확인: 백엔드는 `BUILD SUCCESSFUL`, 프론트는 각 명령이 오류 없이 끝난다.
- 실패 시: 테스트 DB(`eduhub_test`)와 `.env` 값이 비어 있지 않은지 확인한다. 그래도 안 되면 팀 채널에 로그와 함께 문의한다.

## 2. 배포 (스테이징 백엔드)

- 언제: `main`에 `backend/**`, `libs/**` 등 배포 대상 변경이 병합되면 `deploy-backend` 워크플로가 자동으로 시작한다. 수동 실행도 가능하다.
- 누가: 병합한 사람이 진행 상황을 지켜보고, Environment `staging`의 필수 승인자가 승인한다.
- 어디서: GitHub 저장소의 Actions 탭, 스테이징 PC(self-hosted runner).
- 순서:
  1. 배포할 버전을 확인한다. 버전은 커밋 SHA 앞 12자다. `git rev-parse --short=12 main`(Git Bash 또는 PowerShell, 최신 main을 `git pull`한 뒤)으로 확인한다. 워크플로가 SHA 앞 12자를 쓰므로 `--short=12`를 꼭 붙인다.
  2. Actions -> `deploy-backend` 실행을 열고 build 잡이 성공했는지 본다.
  3. deploy 잡이 "Waiting for approval" 상태면 승인자가 Review deployments에서 승인한다.
  4. deploy 잡이 끝나면 스모크 단계(`/api/health`가 UP, `/api/v1/courses`가 200)가 통과했는지 본다.
- 확인 방법(PowerShell, 아무 PC에서. `<APP_URL>`은 Environment 변수 `APP_URL` 값):
  ```
  Invoke-WebRequest -UseBasicParsing <APP_URL>/api/health
  ```
  스테이징 PC의 `deploy-history.log` 마지막 줄이 `ok`이고 `current.txt`가 방금 버전이다.
- 스크립트 실행 위치: 스테이징 PC의 저장소 clone 폴더(또는 runner 작업 폴더 `_work\EduHub\EduHub`)에서 실행한다. 아래와 3절의 `.\scripts\...` 경로는 그 폴더 기준이다.
- 수동 배포(runner를 못 쓸 때, 스테이징 PC에서 관리자 셸이 아니라 runner와 같은 일반 계정의 PowerShell로 실행한다. jar는 Actions의 `backend-jar` artifact에서 내려받는다):
  ```
  $env:DB_URL = '...'; ...   # 값은 시크릿 소유자에게 받는다. 이력(history)에 남기지 않도록 주의
  .\scripts\deploy-backend.ps1 -Root <BACKEND_ROOT> -Jar C:\경로\eduhub-<SHA12>.jar
  ```
  시크릿 환경 변수 4개를 모두 주면 `config\application.properties`를 새로 쓰고, 하나도 안 주면 기존 파일을 그대로 쓴다. 일부만 주면 스크립트가 빠진 변수 이름을 알려 주고 중단한다. 비ASCII 문자는 `.properties` 규칙에 맞게 `\uXXXX`로 자동 변환된다. 파일 접근 허용 대상은 SYSTEM(전체), Administrators(전체), runner 계정(수정), 예약 작업 계정(읽기, `-ServiceAccount`)뿐이다. ACL은 파일을 처음 만들 때만 설정하고, 이미 있는 파일은 그대로 덮어쓴다.
- 실패 시: 스크립트가 헬스 실패를 감지하면 이전 버전으로 자동 복구하고 exit 1로 끝난다. `broken.txt`에 실패한 버전이 남는다. 로그는 `<BACKEND_ROOT>\logs\eduhub.log`를 본다. 원인을 모르겠으면 3절로 가서 상태를 확정하고 6절로 에스컬레이션한다.

## 3. 롤백

- 판단 기준(아래 중 하나면 롤백한다):
  - 배포 후 `/api/health`가 UP이 아니고 자동 복구도 안 됐다.
  - 핵심 화면(과정 목록, 신청)이 오류를 낸다.
  - 원인을 15분 안에 못 찾는다.
- 누가: 승인자 또는 당직자. 어디서: GitHub Actions 또는 스테이징 PC.

### A. Actions에서 롤백 (기본)

- 명령(PowerShell 또는 Git Bash, `gh` 로그인 필요):
  ```
  gh workflow run deploy-backend.yml -f rollback=true
  ```
  특정 버전으로: `gh workflow run deploy-backend.yml -f version=<SHA12>` (releases 폴더에 남아 있는 버전만 가능).
  웹에서는 Actions -> deploy-backend -> Run workflow에서 `rollback`을 체크한다.
- 승인자가 승인하면 build 없이 `previous.txt`의 버전으로 되돌린다(한 단계만).
- 확인: 2절의 확인 방법과 같다. `current.txt`가 이전 버전이다.
- 실패 시: C로 간다.

### B. revert PR

- 언제: 문제 커밋이 명확하고 시간이 있을 때. A로 서비스를 먼저 살린 뒤 진행한다.
- 방법(Git Bash): `git revert <문제 커밋>` -> 브랜치 푸시 -> PR -> CI 통과 -> main 병합. 병합되면 자동 배포된다.

### C. 스테이징 PC에서 직접 롤백

- 어디서: 스테이징 PC, PowerShell(일반 사용자, 관리자 아님).
  ```
  .\scripts\deploy-backend.ps1 -Root <BACKEND_ROOT> -Rollback
  .\scripts\deploy-backend.ps1 -Root <BACKEND_ROOT> -Version <SHA12>
  ```
- 확인: `deploy-history.log` 마지막 줄이 `rollback ... ok`, 헬스 UP.
- 실패 시: 예약 작업 상태를 확인한다(`Get-ScheduledTask -TaskName EduHubBackend`). `logs\eduhub.log`를 본 뒤 6절로 에스컬레이션한다.

### 롤백 뒤 필수 조치

1. 장애 버전은 `broken.txt`에 있다. 같은 버전을 다시 배포하지 않는다(스크립트도 `-Rollback`/`-Version`이 `broken.txt`의 버전이면 거부한다).
2. main에는 문제 커밋이 그대로 있다. 다음 main 변경이 자동 배포되므로 revert PR(B)이나 수정 PR을 먼저 만든다.
3. DB 마이그레이션이 포함된 버전이었다면 스키마는 자동으로 돌아가지 않는다. 롤백 전에 개발 담당에게 호환 여부를 확인한다.
4. 팀 채널에 원인, 영향 범위, 조치를 남긴다.

## 4. 프론트 배포·롤백

### 구성

- 화면 폴더(`<FRONTEND_WEB_ROOT>`는 Environment 변수 값):

  | 폴더 | 앱 |
  | --- | --- |
  | `<FRONTEND_WEB_ROOT>\shell` | shell (첫 화면, 로그인, 상단 바) |
  | `<FRONTEND_WEB_ROOT>\mfe\course` | course-mfe (과정 목록·상세, 관리) |
  | `<FRONTEND_WEB_ROOT>\mfe\enrollment` | enrollment-mfe (신청, 내 신청, 명단) |

- nginx가 이 폴더를 서비스하고, `/api`는 8080의 백엔드로 넘긴다. 백엔드는 화면 파일을 갖지 않는다.
- 앱은 따로 배포된다. 한 앱만 바뀌면 그 앱 폴더만 교체한다. nginx 재시작은 필요 없다(폴더 이름 바꾸기로 교체).
- 배포 기록: `<FRONTEND_WEB_ROOT>\deploy-history.log`(시각, deploy 또는 rollback, 앱, ok 또는 fail:사유).
- 앱 폴더 옆에 `.new`(복사 중), `.prev`(직전 버전), `.broken`(롤백으로 내려온 버전)이 생긴다.

### ① 평소 배포 (자동)

- 언제: `main`에 `frontend/**`나 배포 스크립트 변경이 병합되면 `deploy-frontend` 워크플로가 자동으로 시작한다. 수동 실행도 가능하다.
- 누가: 병합한 사람이 지켜보고, Environment `staging`의 필수 승인자가 승인한다.

| 순서 | 누가 | 할 일 | 확인 |
| --- | --- | --- | --- |
| 1 | 병합한 사람 | PR을 `main`에 병합한다. | Actions에 `deploy-frontend` 실행이 생긴다. |
| 2 | 병합한 사람 | `changes` 잡의 로그에서 BASE(기준 커밋)와 `selected: apps=[...]`를 본다. | 기준은 deploy-frontend의 마지막으로 성공한 push 실행의 커밋이고, 그 이후 바뀐 앱이 모두 들어 있다(성공 기록이 없으면 셋 다). 승인 대기 중 병합이 쌓여 중간 실행이 취소되거나 실행이 실패해도 다음 성공 배포에 그 변경이 포함된다. 공통 변경(`frontend/packages`, `package.json`, lock)이면 3개 모두 나온다. `[]`이면 배포할 앱이 없는 것이다. |
| 3 | 승인자 | deploy 잡이 "Waiting for approval"이면 Review deployments에서 승인한다. | 잡이 시작된다. |
| 4 | 자동 | 앱마다 폴더를 교체한다. 순서는 remote(course-mfe, enrollment-mfe) 먼저, shell 마지막이다. | 로그에 `Deployed: <앱> -> <폴더>`가 앱마다 나온다. |
| 5 | 자동 | 스모크 5개: `/`, `/courses`, `/mfe/course/remoteEntry.js`, `/mfe/enrollment/remoteEntry.js`, `/api/v1/courses`가 모두 200. | 로그에 `OK: <주소>`가 5번 나온다. |
| 6 | 병합한 사람 | 브라우저에서 강력 새로고침(Ctrl+F5) 후 바뀐 화면, 로그인, 과정 목록을 직접 본다. | 화면이 정상이고 콘솔에 오류가 없다. |

- 배포는 PR 필수 체크(`backend`, `frontend`)가 main을 지킨다는 전제로 CI를 기다리지 않는다. 대신 build 잡이 앱별 테스트와 `build:deploy`를 다시 돌린다.
- 확인 방법(PowerShell, `<APP_URL>`은 Environment 변수 `APP_URL` 값):
  ```
  Invoke-WebRequest -UseBasicParsing <APP_URL>/mfe/course/remoteEntry.js
  Get-Content <FRONTEND_WEB_ROOT>\deploy-history.log -Tail 5
  ```

### ② 언제 되돌리나

| 상황 | 조치 |
| --- | --- |
| 스모크가 실패했다 (폴더는 이미 교체된 상태) | 로그의 `OK:`/`retry`로 어느 경로가 실패했는지 본다. `/api/v1/courses`만 실패하면 백엔드 문제이므로 프론트 롤백은 소용없다. 3절(백엔드 확인)로 간다. 화면 경로(`/`, `/courses`, `remoteEntry.js`)가 실패했으면 바로 롤백한다(③). |
| deploy 스텝이 중간에 실패했다 (앱을 순서대로 교체하다 하나에서 멈춤: 앞 앱은 새것, 뒤 앱은 옛것) | 실패한 앱은 스크립트가 원래 버전을 그대로 두거나 되돌렸으므로 롤백하지 않는다. 먼저 `<FRONTEND_WEB_ROOT>\deploy-history.log`로 앱별 상태(`deploy ... ok` 또는 `fail:`)를 확인한다. 보통은 원인을 고친 뒤 같은 커밋으로 수동 실행(`app` 선택)해 나머지를 배포한다. 새것이 나간 앱 때문에 화면이 깨졌을 때만 `Deployed:`가 찍힌 앱을 하나씩 롤백한다. |
| 화면이 깨졌다, 로그인·신청이 안 된다, 콘솔에 `remoteEntry` 오류가 보인다 | 롤백한다(③). |
| 문구·스타일만 틀렸고 기능은 된다 | 롤백하지 않고 수정 PR로 고친다. |

- 원인을 15분 안에 못 찾으면 롤백한다.
- 누가: 승인자 또는 당직자.

### ③ 되돌리는 방법

#### A. Actions에서 롤백 (기본)

1. Actions -> `deploy-frontend` -> Run workflow를 연다.
2. `app`에 문제 앱을 고르고(공통 변경이었다면 함께 나간 앱 모두, ④ 참고) `rollback`을 체크해 실행한다. **`app` 기본값이 `all`이라, 앱을 고르지 않고 `rollback`만 체크하면 세 앱이 모두 롤백된다.**
3. 승인자가 Review deployments에서 승인한다. build 없이 각 앱의 `.prev`로 되돌린다.
4. 확인: 로그에 `Rolled back: <앱> ...`, 스모크 5개 `OK`, 브라우저 Ctrl+F5 후 정상.
- 실패하면 C로 간다.

#### B. revert PR

- 언제: 항상. A를 했어도 B는 한다(안 하면 main에 문제 코드가 남는다. ④ 참고).
- 방법(Git Bash): `git revert <문제 커밋>` -> 브랜치 푸시 -> PR -> CI 통과 -> `main` 병합. 병합되면 ①대로 자동 배포된다.

#### C. 스테이징 PC에서 직접 (러너나 GitHub가 안 될 때)

- 어디서: 스테이징 PC의 **사람이 받아 둔 저장소 폴더**(러너 작업 폴더 `_work`가 아니다). runner와 같은 일반 계정의 PowerShell.
- 직전 버전으로 롤백(앱마다 한 번씩):
  ```
  .\scripts\deploy-frontend.ps1 -App course-mfe -WebRoot <FRONTEND_WEB_ROOT> -Rollback
  ```
  `-App`은 `shell`, `course-mfe`, `enrollment-mfe` 중 하나다.
- 특정 정상 커밋을 다시 빌드해 배포(롤백할 `.prev`가 없거나 더 앞 버전으로 가야 할 때):
  ```
  git switch --detach <커밋>
  cd frontend
  npm ci
  npm run build:deploy -w apps/course-mfe
  cd ..
  Copy-Item frontend\apps\course-mfe\dist C:\temp\course-dist -Recurse
  git switch main
  .\scripts\deploy-frontend.ps1 -App course-mfe -Source C:\temp\course-dist -WebRoot <FRONTEND_WEB_ROOT>
  ```
  옛 커밋에는 배포 스크립트가 없을 수 있어서, 빌드만 그 커밋에서 하고 배포 스크립트는 `main`의 것을 쓴다. `C:\temp\course-dist`는 없는 경로여야 한다(있으면 `dist` 폴더가 그 안에 들어간다). 쓰고 나면 지운다.
- 확인: `deploy-history.log` 마지막 줄이 `rollback ... ok`(또는 `deploy ... ok`), 브라우저 Ctrl+F5 후 정상.

#### 롤백은 한 단계만 된다

앱마다 `.prev`가 하나뿐이다. 롤백하면 `.prev`는 현재 폴더가 되어 사라진다.

| 순서 | 동작 | 현재 | `.prev` | `.broken` |
| --- | --- | --- | --- | --- |
| 1 | 배포 v1 | v1 | 없음 | 없음 |
| 2 | 배포 v2 | v2 | v1 | 없음 |
| 3 | 배포 v3 | v3 | v2 (v1은 지워짐) | 없음 |
| 4 | 롤백 | v2 | 없음 | v3 |
| 5 | 다시 롤백 | v2 | 없음 | v3 (실패: `no previous version for <앱>`) |
| 6 | 배포 v4 | v4 | v2 | v3 |
| 7 | 롤백 | v2 | 없음 | v4 (v3은 덮어써져 사라짐) |

- `.broken`은 다음 롤백 때 덮어써진다. 원인 조사에 쓸 거면 롤백 직후 다른 곳으로 복사한다:
  ```
  Copy-Item <FRONTEND_WEB_ROOT>\mfe\course.broken C:\temp\course-broken -Recurse
  ```
- 두 단계 이상 되돌려야 하면 C의 "특정 정상 커밋을 다시 빌드해 배포"를 쓴다.

### ④ 롤백 뒤 반드시

1. main에는 문제 코드가 그대로 있다. 다음 병합 때 그 코드가 다시 배포된다. 앱 고르기가 "마지막으로 성공한 배포 이후 바뀐 앱 전부"이므로, 롤백한 앱도 그 사이에 바뀌었으면 다음 배포에 다시 포함된다. revert PR(B)이나 수정 PR을 먼저 만든다.
2. 급하게 다른 병합이 계속 들어오면 Actions -> `deploy-frontend` -> Disable workflow로 자동 배포를 잠시 멈추고, revert/수정 PR이 배포된 뒤 Enable workflow로 되살린다. Enable을 잊지 않는다.
3. 공통 변경(`frontend/packages`, `package.json`, lock)이 들어간 배포를 되돌릴 때는 그때 함께 나간 앱 모두를 되돌린다. 앱마다 버전이 달라지면 화면끼리 안 맞을 수 있다.
4. 그 배포에서 나가지 않은 앱은 되돌리지 않는다. 실제로 나간 앱은 그 실행의 deploy 로그의 `Deployed: <앱> -> ...` 줄과 `<FRONTEND_WEB_ROOT>\deploy-history.log`의 `deploy ... ok` 줄로 확인한다(`changes` 로그의 `apps=[...]`는 계획일 뿐, 중간에 멈췄으면 실제와 다르다).
   - `app: all` 롤백은 그 배포에서 **모든 앱이 나갔을 때만** 쓴다. 아니면 나간 앱만 `app`을 하나씩 골라 실행한다.
   - `.prev`가 없는 앱이 섞인 채 `all`로 롤백하면 그 앱에서 `no previous version`으로 멈추고 뒤의 앱은 처리되지 않는다. 남은 앱은 하나씩 다시 실행한다.
5. 팀 채널에 원인, 영향 범위, 조치를 남긴다.

## 5. 수동 핫픽스

- 언제: 운영 중 급한 수정이 필요하고, 정상 개발 흐름을 기다릴 수 없을 때.
- 누가: 개발자 + 승인자 1명.
- 방법(Git Bash):
  1. `git switch main && git pull`, `git switch -c hotfix/<설명>`
  2. 최소한만 수정, 로컬에서 `./gradlew build` 통과(1절).
  3. PR을 `main`으로 올린다. 필수 체크(`backend`/`frontend`)를 건너뛰지 않는다.
  4. 병합되면 2절의 자동 배포를 따른다. 급하면 수동 배포(2절)를 쓰되 CI 통과한 커밋의 jar만 쓴다.
- 확인: 2절의 확인 방법. 실패 시 3절.
- 병합 후: 핫픽스 내용을 팀 채널에 공유한다.

## 6. 연락처와 권한

값은 적지 않는다. 담당자가 정해지면 채운다.

| 역할 | 담당 | 연락 방법 |
| --- | --- | --- |
| Environment `staging` 승인자 | (미정) | (미정) |
| 시크릿 소유자(DB, JWT 값을 알고 있는 사람) | (미정) | (미정) |
| 스테이징 PC 관리자 | (미정) | (미정) |
| 에스컬레이션 1차 | (미정) | (미정) |
| 에스컬레이션 2차 | (미정) | (미정) |

- 시크릿 위치: GitHub 저장소 Settings -> Environments -> `staging` -> Secrets (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `EDUHUB_JWT_SECRET`). 스테이징 PC에서는 `<BACKEND_ROOT>\config\application.properties`.
- 새 JWT 비밀 생성(PowerShell): `.\scripts\new-jwt-secret.ps1` (화면에만 출력된다. 파일에 저장하지 않는다).
- 에스컬레이션: 30분 안에 복구 못 하면 1차, 그래도 안 되면 2차에게 연락한다.

## 부록. 최초 설정 체크리스트 (사람이 할 일)

- [ ] `main` 보호 규칙: 필수 상태 체크 `backend`, `frontend`.
- [ ] Environment `staging` 생성:
  - [ ] 필수 승인자 지정
  - [ ] 시크릿 4개: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `EDUHUB_JWT_SECRET`
  - [ ] 변수 4개: `BACKEND_ROOT`, `APP_URL`, `SERVICE_ACCOUNT`, `FRONTEND_WEB_ROOT`
    - `FRONTEND_WEB_ROOT`: 화면 폴더의 부모(예: `C:\eduhub-staging\web`). 비어 있으면 프론트 배포가 `FRONTEND_WEB_ROOT variable is empty`로 멈춘다.
    - `APP_URL`: nginx 주소(끝에 `/` 없이. 예: `http://localhost`, 80 포트를 못 쓰면 `http://localhost:8088`). 프론트 스모크가 이 주소로 가고, 백엔드 배포 스모크(`/api/health`)도 nginx를 거쳐 백엔드에 닿는다.
    - `SERVICE_ACCOUNT`: 예약 작업 EduHubBackend를 실행하는 계정(스크립트 기본은 runner 계정과 같은 계정). config 읽기 권한 부여 대상. 비어 있으면 runner 계정만 읽을 수 있어, 두 계정이 다르면 앱이 설정을 못 읽는다(배포 로그에 경고가 나온다).
  - [ ] 배포 브랜치는 `main`으로 제한
- [ ] 스테이징 PC에 self-hosted runner 설치: label `eduhub-staging`(윈도우 기본 라벨과 함께), 서비스로 실행(`--runasservice`, 기본 계정 `NT AUTHORITY\NETWORK SERVICE`), 관리자 계정은 쓰지 않는다.
- [ ] self-hosted runner 노출 범위(필수):
  - [ ] 저장소는 private이어야 한다.
  - [ ] runner는 이 저장소 전용으로만 쓴다(다른 저장소·조직과 공유하지 않는다).
  - [ ] 외부 협력자와 fork의 워크플로는 승인 후에만 실행한다(Settings -> Actions의 승인 정책).
  - [ ] 저장소 쓰기 권한자를 최소로 둔다.
  - [ ] runner 계정 권한: `<BACKEND_ROOT>` 읽기/쓰기, `EduHubBackend` 작업 시작/중지만. 관리자, 도메인 관리자, 다른 폴더 권한은 주지 않는다.
- [ ] runner 계정이 `EduHubBackend` 작업을 Start/Stop할 권한이 있는지 확인한다(register-backend-task.ps1이 부여한다. 그 계정으로 `Start-ScheduledTask -TaskName EduHubBackend`와 `Stop-ScheduledTask`가 되는지 확인한다. Actions에서 `runner-check`를 `task_control`을 체크해 실행하면 runner 계정으로 작업 조회와 시작·중지를 시험한다. 작업이 이미 Running이면 시작·중지는 건너뛴다).
- [ ] `<BACKEND_ROOT>\config\application.properties`는 첫 배포 후 권한을 확인한다(`icacls <경로>`): 상속 없음, 허용 대상은 SYSTEM(전체), Administrators(전체), runner 계정(수정), 예약 작업 계정(읽기)뿐이어야 한다. config 폴더는 register-backend-task.ps1이, 파일은 배포 스크립트가 설정하지만 직접 확인한다. 배포 스크립트가 기존 설정 파일에 쓰지 못하면(소유자가 runner가 아닌 경우), 관리자 PowerShell에서 파일 소유자를 runner 계정으로 바꾸거나(`icacls <file> /setowner <runner>`) 파일을 지우고 재배포한다. 폴더 권한 자체가 틀렸다면 register-backend-task.ps1을 다시 실행한다.
- [ ] 스테이징 PC에 Java 8 JRE 설치 확인(`java -version`).
- [ ] 스테이징 PC, 관리자 PowerShell: `Set-ExecutionPolicy RemoteSigned -Scope LocalMachine`
- [ ] 스테이징 PC, 관리자 PowerShell(일반 권장 구성): `.\scripts\register-backend-task.ps1 -Root C:\eduhub-staging\backend -JavaExe 'C:\Program Files\Java\jdk1.8.0_202\bin\java.exe'`. 기본값은 runner 계정과 작업 계정 모두 `NT AUTHORITY\NETWORK SERVICE`(관리자 아님, 비밀번호 없음)다. `-User`로 작업 계정을 따로 줄 수 있지만 runner와 계정이 다르면 스크립트가 경고한다(배포의 `Stop-Process` 폴백이 다른 계정의 java를 못 끝낸다). `-Root`는 runner 폴더(`C:\actions-runner`, `-RunnerDir`)·저장소 폴더와 서로 포함 관계가 아니어야 하고, 드라이브 루트·시스템 폴더도 거부된다(링크·정션은 풀지 않으므로 그걸 거쳐 지정하지 않는다). 이후 `Get-ScheduledTask -TaskName EduHubBackend`로 확인.
  - 스크립트가 `<BACKEND_ROOT>`에 runner 계정 수정 권한(상속)을 주고, 다른 작업 계정이면 읽기·실행(logs는 수정, 로그 파일을 써야 한다)을 준다. runner가 Administrators 멤버가 아니면 작업 계정과 같아도 runner 계정에 작업 보기·시작·중지(`FRFX`) 권한을 준다(작업은 관리자가 등록하므로 필요하다). 다시 실행해도 안전하다.
  - Environment 변수 `SERVICE_ACCOUNT`는 작업 계정과 같게 `NT AUTHORITY\NETWORK SERVICE`로 둔다.
- [ ] **권장 구성: runner 서비스와 `EduHubBackend` 작업을 둘 다 `NT AUTHORITY\NETWORK SERVICE`로 돌린다**(비밀번호 없음, 관리자 아님). 순서:
  1. 관리자 PowerShell에서 `Set-ExecutionPolicy RemoteSigned -Scope LocalMachine`
  2. runner는 `--runasservice`로 등록한다(기본 계정이 NETWORK SERVICE. 이미 되어 있으면 생략).
  3. 관리자 PowerShell에서 `.\scripts\register-backend-task.ps1 -Root C:\eduhub-staging\backend -JavaExe '<java.exe 경로>'`
  4. Environment 변수 `SERVICE_ACCOUNT=NT AUTHORITY\NETWORK SERVICE`
  5. Actions에서 `runner-check`를 `task_control`을 체크해 실행: 작업 조회와 시작·중지가 되는지 확인. 작업 ACE가 `FRFX`라 Stop까지 되는지는 이 실행으로 실측한다.
  - 계정을 같게 두는 이유: 계정이 다르면 배포 스크립트의 `Stop-Process` 폴백이 다른 계정의 java를 끝내지 못해 배포가 60초 뒤 멈춘다. 스크립트는 계정이 다르면 경고한다.
  - NETWORK SERVICE에 필요한 추가 권한: runner는 `<FRONTEND_WEB_ROOT>` 수정 권한이 있어야 한다(아래 항목). `java.exe`는 읽기·실행 권한이 필요하다(`Program Files`는 기본 허용). DB가 같은 PC여도 접속은 TCP라 계정과 무관하다.
  - runner는 `<BACKEND_ROOT>`의 jar를 교체할 수 있으므로 사실상 작업 계정으로 코드를 실행할 수 있다(두 계정을 나눠도 같다). 작업 계정은 `logs`에 수정 권한이 있다.
- [ ] 스테이징 PC에 nginx(Windows 판)를 설치한다(예: `C:\nginx`):
  - [ ] 저장소의 `deploy\nginx\eduhub.conf`를 nginx 폴더의 `conf\nginx.conf`로 복사한다(원본은 `nginx.conf.bak`으로 남긴다).
  - [ ] 파일 안의 `WEB ROOT` 표시 두 곳(`root "C:/EduHub/run/web/shell"`, `root "C:/EduHub/run/web"`)을 `FRONTEND_WEB_ROOT`로 바꾼다. 경로 구분자는 `/`로 쓴다(예: `C:/eduhub-staging/web/shell`, `C:/eduhub-staging/web`).
  - [ ] 80 포트를 다른 프로그램이 쓰고 있으면 `listen 80;`을 `listen 8088;`로 바꾸고 `APP_URL`도 `:8088`로 맞춘다.
  - [ ] 문법 검사, 시작, 설정 다시 읽기, 중지(PowerShell, nginx 폴더에서):
    ```
    .\nginx.exe -t
    Start-Process .\nginx.exe
    .\nginx.exe -s reload
    .\nginx.exe -s stop
    ```
    `nginx -t`가 `syntax is ok`, `test is successful`이어야 한다. 설정을 고친 뒤에는 `-t` 후 `reload`. 화면 배포 때는 reload가 필요 없다.
  - [ ] 회사 PC 보안 프로그램이 서명 없는 `nginx.exe`를 막으면 보안 프로그램을 끄지 말고 IT에 예외를 요청한다.
- [ ] runner 계정에 `<FRONTEND_WEB_ROOT>` 읽기/쓰기(수정) 권한을 준다. nginx를 실행하는 계정에는 읽기 권한이 필요하다.
- [ ] 첫 배포를 2절대로 실행하고 스모크를 확인한다.
- [ ] 첫 프론트 배포는 Actions에서 `deploy-frontend`를 Run workflow(`app`: `all`)로 실행한다. 4절 ①의 스모크 5개와 브라우저 확인(Ctrl+F5)까지 본다. 첫 배포에는 `.prev`가 없으므로 이때는 롤백되지 않는다.
