# frontend/CLAUDE.md

## 구조 (D-37, NFR-07)

| 앱·패키지 | 포트 | 맡는 것 |
|---|---|---|
| `apps/shell` (host) | 3000 | 테마·글꼴, 라우팅, 상단 바, 로그인(`AuthContext`·`RequireAuth`), remote 조립과 오류 경계 |
| `apps/course-mfe` (remote `courseMfe`) | 3001 | 과정 목록·상세·관리 |
| `apps/enrollment-mfe` (remote `enrollmentMfe`) | 3002 | 신청 버튼, 내 신청 내역, 명단·수료 |
| `packages/api-client` | - | 생성 클라이언트, `http`(토큰·401), `tokenStore`, API 인스턴스 |
| `packages/ui` | - | 두 remote가 함께 쓰는 부품, `useSessionUser` |

개발 실행: `npm run dev:course`, `npm run dev:enrollment`, `npm run dev:shell` (각각 다른 창) → http://localhost:3000

## MFE 경계 (반드시 지킨다)

- 공유 의존성: `react`, `react-dom`, `react-router-dom`, `@mui/material`, `@emotion/react`, `@eduhub/api-client`는 모든 앱의 federation `shared`에 singleton으로, 버전도 같게 둔다. 하나를 바꾸면 세 앱의 `vite.config.ts`·`package.json`을 함께 바꾼다.
- 테마: `ThemeProvider`·`CssBaseline`·글꼴은 shell에만 둔다. remote는 만들지 않는다.
- API: 모든 호출은 `@eduhub/api-client`의 인스턴스로만 한다. 주소(`localhost:8080` 등)를 코드에 쓰지 않는다.
- 모듈 경계: remote끼리, remote에서 shell로 import하지 않는다. 공통 부품은 `packages/ui`로. 두 remote를 한 화면에 합치는 것은 shell 라우트(슬롯 `renderSessionAction`)가 한다.
- 로그인 상태: remote는 `useAuth`가 아니라 `@eduhub/ui`의 `useSessionUser()`를 쓴다(D-38). 화면 표시용이며 최종 판단은 서버의 401·403.
- remote가 새 화면을 노출하면 remote `vite.config.ts`의 `exposes`, shell `src/remotes.d.ts`, shell 테스트의 `src/test/remotes/`를 함께 바꾼다.

## 코드 규칙

- UI는 MUI 컴포넌트로 만든다.
- API 호출은 백엔드 OpenAPI 스펙에서 생성한 Axios 클라이언트로만 한다. 요청 코드를 손으로 쓰지 않는다(NFR-04).
- 서버 데이터 조회는 커스텀 훅(`src/hooks/useXxx.ts`)으로 감싼다.
  - 예외: 인증 Provider(`apps/shell/src/auth/AuthContext.tsx`)는 `authApi`를 직접 부른다.
- 화면 컴포넌트는 API를 직접 부르지 않고 커스텀 훅을 쓴다.

## 한 주소 배포 (D-39)

`npm run build:deploy` → `scripts/deploy-frontend.ps1 -App <shell|course-mfe|enrollment-mfe>`. 화면 폴더 구성은 `<WebRoot>\shell`, `\mfe\course`, `\mfe\enrollment`이고 nginx가 서비스한다(`deploy/nginx/eduhub.conf`). 절차는 `docs/runbook.md` 4절.
