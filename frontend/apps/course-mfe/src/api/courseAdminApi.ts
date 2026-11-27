import { Configuration, CourseAdminApi } from '@eduhub/api-client';
import { http } from './http';

// 관리자용 생성 클라이언트 인스턴스는 여기서만 만든다 (FR-03, NFR-04). basePath 설명은 courseApi.ts와 같다.
export const courseAdminApi = new CourseAdminApi(
  new Configuration({ basePath: window.location.origin }),
  undefined,
  http,
);
