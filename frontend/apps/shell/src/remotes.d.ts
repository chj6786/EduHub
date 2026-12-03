// remote 모듈 타입 (dts: false 이므로 손으로 선언한다, D-37). props는 각 remote의 원본 컴포넌트와 맞춘다.
declare module 'courseMfe/CourseListPage' {
  import type { ComponentType } from 'react';

  const CourseListPage: ComponentType<{ onSelectCourse?: (courseId: number) => void }>;
  export default CourseListPage;
}

declare module 'courseMfe/CourseDetailPage' {
  import type { CourseDetailResponse, SessionResponse } from '@eduhub/api-client';
  import type { ComponentType, ReactNode } from 'react';

  const CourseDetailPage: ComponentType<{
    courseId: number;
    onBack: () => void;
    renderSessionAction?: (session: SessionResponse, course: CourseDetailResponse) => ReactNode;
    reloadKey?: number;
  }>;
  export default CourseDetailPage;
}

declare module 'courseMfe/AdminCoursePage' {
  import type { ComponentType } from 'react';

  const AdminCoursePage: ComponentType;
  export default AdminCoursePage;
}

declare module 'enrollmentMfe/EnrollButton' {
  import type { ComponentType, ReactNode } from 'react';

  export const EnrollButton: ComponentType<{
    sessionId: number;
    startDate: string;
    sessionStatus: string;
    courseStatus: string;
  }>;
  export const EnrollmentStatusProvider: ComponentType<{ children: ReactNode; onEnrolled?: () => void }>;
}

declare module 'enrollmentMfe/MyEnrollmentsPage' {
  import type { ComponentType } from 'react';

  const MyEnrollmentsPage: ComponentType;
  export default MyEnrollmentsPage;
}

declare module 'enrollmentMfe/RosterPage' {
  import type { ComponentType } from 'react';

  const RosterPage: ComponentType;
  export default RosterPage;
}
