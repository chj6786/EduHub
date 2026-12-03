# 7회차: CI·환경 분리·스테이징 배포·사내 공통 모듈·토큰 (NFR-05, NFR-06)

- 근거: 커리큘럼 7회차(session-07-cicd-framework-tokens), 예제 35(corp-common)
- 상태: **승인됨 (2026-12-03)** — 사용자: "왠만한건 다 승인, 애매한 것만 질문"
- 리뷰·테스트는 간소화 규칙(CLAUDE.md 개발 절차 2). "불필요한 검증·테스트 제외"

## 사용자 결정 (2026-12-03)

- 범위: CI + 필수 체크, 프로필·비밀 정리 + 런북, 스테이징 자동 배포, corp-common(필요한 부분만) + 토큰(개선만, 리포트는 측정 칸 비움)
- 6회차 MFE 분리를 하지 않았으므로 프론트 3개 앱 자동 배포(7-3)는 제외. JDK 21 대신 이 프로젝트의 Java 8.
- JaCoCo 커버리지 70% 게이트는 넣지 않는다.
- push: 작업 브랜치만 push하고 PR로 main에 올린다. main 보호 규칙·Environment·self-hosted runner·시크릿은 사람이 GitHub 화면에서 설정한다.
- `application-prod.yml`은 protect-files 훅 규칙의 1회 예외로 만든다(값 없이 변수만).
- corp-common: 강의의 응답 감싸기(ApiResponse)는 하지 않는다(프론트 전체 변경). 오류는 ErrorCode+BizException, 사용자는 corp-common CurrentUser로 바꾸고, ArchUnit은 "컨트롤러→Repository 금지", "RuntimeException 직접 생성 금지"만. 기존 오류 응답 형식(`ErrorResponse{code,message,fieldErrors}`)은 유지한다.

## 작업

| # | 브랜치 | 내용 | 파일 |
|---|---|---|---|
| A | `chore/ci-pipeline` | CI: backend(Java 8, PostgreSQL 서비스 컨테이너, `./gradlew spotlessCheck test`), frontend(Node LTS, `npm ci`, `format:check`, `test`, `build`). `permissions: contents: read`, `concurrency`, 액션 버전 고정, 잡 이름 `backend`·`frontend` | `.github/workflows/ci.yml` |
| B | `chore/staging-deploy` | 프로필·비밀(NFR-06): `application-staging.yml`·`application-prod.yml`(변수만, Swagger 끔, 로그 INFO), `.env.example` 정리. 스테이징 배포: `deploy-backend.yml`(build는 ubuntu, deploy는 `[self-hosted, windows, eduhub-staging]` + `environment: staging`, 스모크 `/api/health`·`/api/v1/courses`, rollback·version 입력), `runner-check.yml`, `scripts/deploy-backend.ps1`(releases 5개 보관, 헬스 실패 시 자동 복구, `-Rollback`·`-Version`·`-Jar`), `scripts/register-backend-task.ps1`, `scripts/new-jwt-secret.ps1`. 런북 `docs/runbook.md`(0 증상→절, 1 로컬 빌드, 2 배포, 3 롤백, 5 핫픽스, 6 연락처·권한; 4 프론트 배포는 MFE 분리 후) | 위 파일 |
| C | `feature/corp-common` | `libs/corp-common`(예제 35를 Java 8·Boot 2.7·javax로 이식, AutoConfiguration은 `spring.factories`), composite build, 오류·CurrentUser 전환, `CorpRulesTest`(ArchUnit 2개 규칙), `backend/CLAUDE.md` corp-common 절, `.claude/skills/corp-api/`(SKILL, error-codes, Controller 템플릿) | `libs/`, `backend/` |
| D | `chore/token-usage` | 토큰 개선: settings 읽기 deny(`build/`, `node_modules/`, `dist/`), 탐색용 서브에이전트 `code-explorer`(haiku, 읽기 전용), 루트 CLAUDE.md 정리, `docs/usage-report.md`(측정 칸 비움) | `.claude/`, `CLAUDE.md`, `docs/` |

- 순서: A·B·C 병렬(파일 겹침 없음), D는 마지막(CLAUDE.md·settings).
- 사람이 할 일(런북·PR 본문에 안내): `gh auth login`, main 보호 규칙(필수 체크 `backend`·`frontend`), Environment `staging`(승인자, 시크릿 `DB_URL`·`DB_USERNAME`·`DB_PASSWORD`·`EDUHUB_JWT_SECRET`, 변수 `BACKEND_ROOT`·`APP_URL`), self-hosted runner 설치(label `eduhub-staging`), 토큰 측정.
- 끝: 로컬 main 병합 후 작업 브랜치 push → PR → CI 확인.
