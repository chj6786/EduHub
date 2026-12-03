import { AuthApi, Configuration, CourseAdminApi, CourseApi, EnrollmentAdminApi, EnrollmentApi } from './generated';
import { http } from './http';

export * from './generated';
export { http, UNAUTHORIZED_EVENT } from './http';
export { SESSION_EVENT, TOKEN_STORAGE_KEY, tokenStore } from './tokenStore';
export type { StoredSession, StoredUser } from './tokenStore';

// 생성된 API 인스턴스는 여기서만 만든다 (frontend/CLAUDE.md, NFR-04). 모든 MFE가 같은 인스턴스를 쓴다(D-37).
// basePath를 비우면 생성 코드가 스펙의 서버 주소(localhost:8080)로 돌아가 CORS가 나므로, 현재 출처를 넘겨 개발 서버 프록시(/api)를 타게 한다(빈 문자열 금지).
// 공유 http 인스턴스가 토큰 첨부와 401 처리를 맡는다 (NFR-03).
const configuration = () => new Configuration({ basePath: window.location.origin });

export const authApi = new AuthApi(configuration(), undefined, http);
export const courseApi = new CourseApi(configuration(), undefined, http);
// 관리자용 생성 클라이언트 (FR-03).
export const courseAdminApi = new CourseAdminApi(configuration(), undefined, http);
export const enrollmentApi = new EnrollmentApi(configuration(), undefined, http);
// 명단·수료 (FR-08).
export const enrollmentAdminApi = new EnrollmentAdminApi(configuration(), undefined, http);
