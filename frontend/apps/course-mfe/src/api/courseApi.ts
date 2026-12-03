import { Configuration, CourseApi } from '@eduhub/api-client';
import { http } from './http';

// 생성된 CourseApi 인스턴스는 여기서만 만든다 (frontend/CLAUDE.md, NFR-04).
// basePath를 비우면 생성 코드가 스펙의 서버 주소(localhost:8080)로 돌아가 CORS가 나므로, 현재 출처를 넘겨 개발 서버 프록시(/api)를 타게 한다.
// 공유 http 인스턴스가 토큰 첨부와 401 처리를 맡는다 (NFR-03).
export const courseApi = new CourseApi(new Configuration({ basePath: window.location.origin }), undefined, http);
