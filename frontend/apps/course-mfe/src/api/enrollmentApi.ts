import { Configuration, EnrollmentApi } from '@eduhub/api-client';
import { http } from './http';

// 생성된 EnrollmentApi 인스턴스는 여기서만 만든다 (NFR-04). basePath 설명은 courseApi.ts와 같다(빈 문자열 금지).
export const enrollmentApi = new EnrollmentApi(
  new Configuration({ basePath: window.location.origin }),
  undefined,
  http,
);
