# MFE-06 구현 계획: 마이크로프론트엔드 분리와 한 주소 배포 (6회차) + 프론트 자동 배포 (7회차 7-3·7-4)

- 브랜치: `feature/mfe-split` (main에서). 병렬 작업은 이 브랜치에서 갈라진 워크트리 브랜치로 하고 다시 병합한다.
- 근거: NFR-07(화면은 MFE로 분리), D-02, D-31(6회차에 enrollment-mfe·shell로 옮긴다), NFR-06(배포·롤백 절차)
- 사용자 결정(2026-12-03)
  - 범위: MFE 분리 + 한 주소 배포, 이어서 7회차 프론트 자동 배포·런북. FR-09 알림, 팀 플러그인, 진행 현황 아티팩트는 이번에 하지 않는다.
  - 화면 서빙: **nginx만**. 백엔드는 API만 응답한다(교재 운영 구성). 백엔드 코드는 바꾸지 않는다.

## 결과 구조

| 앱·패키지 | 포트 | 맡는 것 | 하지 않는 것 |
|---|---|---|---|
| `apps/shell` (host) | 3000 | 테마·글꼴·`CssBaseline`, `BrowserRouter`, 상단 바, 로그인 화면·`AuthContext`·`RequireAuth`, 라우트에서 remote 조립, remote 오류 경계 | 업무 화면 |
| `apps/course-mfe` (remote `courseMfe`) | 3001 | 과정 목록·상세, 과정 관리(`/admin`) | 신청, 다른 remote import |
| `apps/enrollment-mfe` (remote `enrollmentMfe`) | 3002 | 신청 버튼(+`EnrollmentStatusProvider`), 내 신청 내역, 명단·수료 | 과정 관리, 로그인 화면 |
| `packages/api-client` | - | 생성 클라이언트 + `http`(토큰 첨부·401 처리) + `tokenStore` + API 인스턴스 5개 | `generated/` 손으로 고치기 |
| `packages/ui` (`@eduhub/ui`, 새로) | - | 두 remote가 함께 쓰는 화면 부품: `PageHeader`, `SectionHeader`, `SessionDateBlock`, `StatusChip`, `EmptyState`, `ConfirmDialog`, `apiError`, `date`, `useSessionUser` | 테마 정의, API 인스턴스 |

- `shared`(모든 앱 같게, singleton): `react`, `react-dom`, `react-router-dom`, `@mui/material`, `@emotion/react`, `@eduhub/api-client`. 플러그인은 `@module-federation/vite`(1.25.x), `dts: false`, 타입은 shell의 `remotes.d.ts`.
- remote는 로그인 사용자를 shell의 `useAuth`가 아니라 `@eduhub/ui`의 `useSessionUser()`로 안다. `tokenStore`가 저장·삭제할 때 `eduhub:session` 이벤트를 보내고, 훅은 이 이벤트와 다른 탭의 `storage` 이벤트로 다시 읽는다(화면 표시용, 최종 판단은 서버의 401·403).
- 상세 화면의 신청 버튼은 지금처럼 슬롯(`renderSessionAction`)이고, 조립은 shell 라우트가 한다.

## 추가 결정 (requirements.md에 기록)

| ID | 결정 |
|---|---|
| D-37 | 화면을 shell(3000)·course-mfe(3001)·enrollment-mfe(3002)로 나눈다(Module Federation, `@module-federation/vite`). remote끼리 import하지 않고, 두 remote가 함께 쓰는 부품은 `packages/ui`에 둔다. D-31의 폴더 규칙은 앱 경계가 대신한다 |
| D-38 | remote는 shell의 `AuthContext`를 쓰지 않고 `tokenStore` 변경 이벤트를 구독하는 `useSessionUser()`로 로그인 상태를 안다 |
| D-39 | 한 주소 배포: 화면 폴더 `<WebRoot>\shell`, `\mfe\course`, `\mfe\enrollment`를 nginx가 서비스하고 `/api`는 백엔드로 넘긴다. 백엔드는 화면 파일을 갖지 않는다. 배포는 앱별 폴더 교체, 롤백은 한 단계(`.prev`) |

## 작업

| ID | 내용 | 주요 파일 | 방식 |
|---|---|---|---|
| T1 | **파일 옮기기 + 공통 패키지** (먼저, 혼자). `git mv`로 1-5 표대로 옮긴다: `api/http.ts`·`tokenStore.ts`(+테스트) → `packages/api-client/src/`, `shared/**` → `packages/ui/src/`, `auth/`·`App.tsx`·`main.tsx`·`theme.ts`(+테스트) → `apps/shell/src/`, `enrollment/**` → `apps/enrollment-mfe/src/`. api-client에 인스턴스 5개(`basePath: window.location.origin` 유지)와 `eduhub:session` 이벤트, vitest(jsdom) 설정. `packages/ui` 패키지 생성과 `useSessionUser`(+테스트) | `frontend/packages/**` | implementer |
| T2 | **shell** (혼자, T1 다음): package.json·vite.config(host, remotes 2개, shared, 3000, `/api` 프록시, `--mode deploy`면 remote 주소를 `/mfe/<앱>/remoteEntry.js`로), `index.html`, `remotes.d.ts`, `App.tsx`의 화면 import를 `React.lazy` + `Suspense` + `RemoteBoundary`로. 옮긴 auth 테스트·App 테스트를 remote mock 기준으로 | `frontend/apps/shell/**` | implementer |
| T3 | **course-mfe를 remote로** (T4와 병렬, 워크트리): federation remote(exposes `./CourseListPage`, `./CourseDetailPage`, `./AdminCoursePage`), 남은 import를 `@eduhub/api-client`·`@eduhub/ui`로, `api/*.ts`는 다시 내보내기만, `main.tsx`는 단독 실행용(테마·AuthProvider 없음), `base`는 deploy 모드에서 `/mfe/course/` | `frontend/apps/course-mfe/**` | implementer (worktree) |
| T4 | **enrollment-mfe를 remote로** (T3과 병렬, 워크트리): package.json(course-mfe와 같은 버전), vite.config(remote, 3002, exposes `./EnrollButton`(Provider 포함), `./MyEnrollmentsPage`, `./RosterPage`), `useAuth` → `useSessionUser`, 테스트 mock 경로, 단독 실행용 `main.tsx`, deploy 모드 `base` `/mfe/enrollment/` | `frontend/apps/enrollment-mfe/**` | implementer (worktree) |
| T5 | **합치기와 마무리**: 워크트리 병합, 루트 `package.json`(`dev:shell` 등, `format`·`format:check`에 `packages/**/src` 추가), `ci.yml` frontend 빌드를 세 앱으로, `frontend/CLAUDE.md`에 MFE 경계 4가지, `requirements.md` D-37~39. **브라우저 확인**: 개발 서버 3개로 5회차 확인 흐름 + M1(remoteEntry가 3001·3002에서), M2(테마 색), M3(course-mfe를 끄면 그 자리만 오류 안내) | 루트 설정, 문서 | 메인 |
| T6 | **한 주소 배포**: 세 앱 `build:deploy`, `scripts/deploy-frontend.ps1`(교재 4-5 그대로, PS 5.1 때문에 메시지는 영어/ASCII), `.gitignore`에 `run/`, 저장소 예시 `deploy/nginx/eduhub.conf`(교재 4-7, `run/web` 기준), 이 PC의 nginx 설정을 `run\web`으로 바꿈(원본은 `nginx.conf.bak`). 확인: http://localhost 에서 G1~G6(새로고침, 캐시 헤더, 재시작 없이 교체·롤백, 백엔드 끄면 `/api` 502) | `frontend/apps/*/package.json`·`vite.config.ts`, `scripts/`, `deploy/` | implementer + 메인 확인 |
| T7 | **7회차 7-3 프론트 자동 배포**: `deploy-frontend.yml`(push `frontend/**`·스크립트, `workflow_dispatch` app·rollback, changes→build matrix→승인 후 self-hosted 배포, remote 먼저 shell 마지막, 스모크 `/`·`/courses`·remoteEntry 2개·`/api/v1/courses`), `scripts/changed-frontend-apps.sh`(9가지 경우를 bash로 시험), 액션 버전 고정·env 전달·`pull_request` 없음 | `.github/workflows/deploy-frontend.yml`, `scripts/changed-frontend-apps.sh` | implementer |
| T8 | **7회차 7-4 런북**: `docs/runbook.md` 4절 "프론트 배포·롤백"(평소 배포, 언제 되돌리나, A 워크플로 롤백 / B revert PR / C 스테이징 PC에서 직접, 롤백 후 할 일), 1절 로컬 빌드에 프론트 명령, 부록에 변수 `FRONTEND_WEB_ROOT`·nginx 설치·`APP_URL`=nginx 주소 | `docs/runbook.md` | implementer |

- 리뷰: T1+T2 묶어서, T3+T4 묶어서, T5+T6 묶어서, T7+T8 묶어서. 끝나면 critical-reviewer 최종 리뷰.
- 테스트: 옮긴 기존 테스트가 모두 그대로 통과하는 것이 기준. 새 테스트는 `useSessionUser`, tokenStore 이벤트, shell의 remote 오류 경계 정도만.
- 커밋 직전에 `npm test`, `format:check`, 세 앱 `build` 전체 실행. 백엔드는 바꾸지 않으므로 백엔드 테스트는 돌리지 않는다.

## 확대 보고에 해당하는 점 (승인 요청)

- 파일 이동이 많아 diff가 1,000줄을 넘는다(대부분 rename). 여러 앱·CI·문서에 걸친다.
- 이 PC의 nginx 설정(`C:\nginx-1.30.8\conf\nginx.conf`)을 `run\web` 구성으로 다시 바꾼다.

## 이번에 하지 않는 것

- FR-09 알림, 팀 플러그인·마켓플레이스, 진행 현황 아티팩트(원하면 따로)
- 백엔드의 화면 서비스(`FrontendResourceConfig` 등), 운영 배포

## 사람이 할 일 (런북 부록에도)

- Environment `staging`에 변수 `FRONTEND_WEB_ROOT`(예: `C:\eduhub-staging\web`) 추가, `APP_URL`은 nginx 주소
- 스테이징 PC nginx 설정을 `deploy/nginx/eduhub.conf` 기준으로, runner 계정에 `FRONTEND_WEB_ROOT` 수정 권한
