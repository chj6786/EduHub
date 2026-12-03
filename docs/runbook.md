# EduHub 운영 런북 (스테이징 백엔드)

Claude 없이 팀원이 그대로 따라 할 수 있게 쓴 문서다. 비밀 값은 이 문서에 쓰지 않는다. 위치만 적는다.
프론트 배포는 4절 참고(6회차 이후).

## 0. 증상 -> 어디로 갈까

| 증상 | 가는 곳 |
| --- | --- |
| 로컬에서 빌드·테스트가 깨진다 | 1절 |
| main에 병합했는데 스테이징에 반영해야 한다 | 2절 |
| 배포 후 `/api/health`가 UP이 아니거나 목록이 안 뜬다 | 3절(롤백) |
| 배포가 승인 대기에서 멈췄다 | 2절, 6절(승인자) |
| 배포 잡이 시작도 안 한다(대기 중) | 부록의 runner 확인, 6절 |
| 운영 중 급한 버그를 빨리 고쳐야 한다 | 5절 |
| 프론트를 배포해야 한다 | 4절 |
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
- 프론트(`frontend/`에서, 코드가 생긴 뒤): 프로젝트의 `frontend/CLAUDE.md`에 적힌 `npm` 명령을 쓴다.
- 확인: 명령이 `BUILD SUCCESSFUL`로 끝난다.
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

## 4. 프론트 배포

6회차 MFE 분리 후 작성.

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
  - [ ] 변수 3개: `BACKEND_ROOT`, `APP_URL`, `SERVICE_ACCOUNT`
    - `SERVICE_ACCOUNT`: 예약 작업 EduHubBackend를 실행하는 계정. config 읽기 권한 부여 대상. 비어 있으면 runner 계정만 읽을 수 있어, 두 계정이 다르면 앱이 설정을 못 읽는다(배포 로그에 경고가 나온다).
  - [ ] 배포 브랜치는 `main`으로 제한
- [ ] 스테이징 PC에 self-hosted runner 설치: label `eduhub-staging`(윈도우 기본 라벨과 함께), 서비스로 실행, 관리자 계정은 쓰지 않는다.
- [ ] self-hosted runner 노출 범위(필수):
  - [ ] 저장소는 private이어야 한다.
  - [ ] runner는 이 저장소 전용으로만 쓴다(다른 저장소·조직과 공유하지 않는다).
  - [ ] 외부 협력자와 fork의 워크플로는 승인 후에만 실행한다(Settings -> Actions의 승인 정책).
  - [ ] 저장소 쓰기 권한자를 최소로 둔다.
  - [ ] runner 계정 권한: `<BACKEND_ROOT>` 읽기/쓰기, `EduHubBackend` 작업 시작/중지만. 관리자, 도메인 관리자, 다른 폴더 권한은 주지 않는다.
- [ ] runner 계정이 `EduHubBackend` 작업을 Start/Stop할 권한이 있는지 확인한다(예: 그 계정으로 `Start-ScheduledTask -TaskName EduHubBackend`와 `Stop-ScheduledTask`가 되는지).
- [ ] `<BACKEND_ROOT>\config\application.properties`는 첫 배포 후 권한을 확인한다(`icacls <경로>`): 상속 없음, 허용 대상은 SYSTEM(전체), Administrators(전체), runner 계정(수정), 예약 작업 계정(읽기)뿐이어야 한다. config 폴더는 register-backend-task.ps1이, 파일은 배포 스크립트가 설정하지만 직접 확인한다. 배포 스크립트가 기존 설정 파일에 쓰지 못하면(소유자가 runner가 아닌 경우), 관리자 PowerShell에서 파일 소유자를 runner 계정으로 바꾸거나(`icacls <file> /setowner <runner>`) 파일을 지우고 재배포한다. 폴더 권한 자체가 틀렸다면 register-backend-task.ps1을 다시 실행한다.
- [ ] 스테이징 PC에 Java 8 JRE 설치 확인(`java -version`).
- [ ] 스테이징 PC, 관리자 PowerShell: `Set-ExecutionPolicy RemoteSigned -Scope LocalMachine`
- [ ] 스테이징 PC, 관리자 PowerShell: `.\scripts\register-backend-task.ps1 -Root <BACKEND_ROOT> -User <예약 작업 실행 계정> -RunnerAccount <runner 서비스 계정> -JavaExe <java.exe 경로>`. 이후 `Get-ScheduledTask -TaskName EduHubBackend`로 확인.
- [ ] `<BACKEND_ROOT>` 폴더에 runner 계정과 작업 실행 계정의 읽기/쓰기 권한을 준다.
- [ ] Actions에서 `runner-check`를 실행해 Java 버전과 계정(관리자가 아닌지)을 확인한다.
- [ ] 첫 배포를 2절대로 실행하고 스모크를 확인한다.
