import type { CourseDetailResponse } from '@eduhub/api-client';
import { useEffect, useRef, useState } from 'react';
import { courseApi } from '../api/courseApi';

export interface UseCourseDetailResult {
  data: CourseDetailResponse | null;
  loading: boolean;
  error: Error | null;
  /** 백엔드가 404(과정 없음)를 돌려주면 true. 이때 error도 함께 채워진다. */
  notFound: boolean;
}

/** axios 오류의 HTTP 상태 코드. course-mfe가 axios에 직접 의존하지 않도록 모양으로만 확인한다. */
function httpStatusOf(e: unknown): number | undefined {
  if (typeof e === 'object' && e !== null && 'response' in e) {
    const response = (e as { response?: { status?: unknown } }).response;
    return typeof response?.status === 'number' ? response.status : undefined;
  }
  return undefined;
}

/**
 * 과정 상세와 회차 조회 (FR-02). 화면 컴포넌트는 courseApi 대신 이 훅을 쓴다.
 * reloadKey가 바뀌면 같은 과정을 조용히 다시 불러온다(신청 뒤 남은 자리 갱신). 이때는 이전 data를 유지하고
 * loading을 켜지 않으며, 실패해도 이전 data를 그대로 둔다.
 */
export function useCourseDetail(courseId: number, reloadKey = 0): UseCourseDetailResult {
  const [data, setData] = useState<CourseDetailResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<Error | null>(null);
  const [notFound, setNotFound] = useState(false);

  const loadedId = useRef<number | null>(null);

  useEffect(() => {
    // 다른 과정으로 빨리 바뀌면 이전 요청의 늦은 응답을 버린다.
    let ignore = false;
    // 같은 과정의 data를 이미 받은 경우(loadedId)만 조용한 재조회다. 과정이 바뀌면 loadedId를 비워,
    // A→B→A처럼 돌아와도 처음 불러오는 것으로 다룬다(data가 없으면 오류를 숨기지 않는다).
    const silent = loadedId.current === courseId;
    if (!silent) {
      loadedId.current = null;
      setData(null);
      setLoading(true);
      setError(null);
      setNotFound(false);
    }

    courseApi
      .detail({ id: courseId })
      .then((response) => {
        if (ignore) return;
        loadedId.current = courseId;
        setData(response.data);
      })
      .catch((e: unknown) => {
        // 조용한 재조회의 실패(404 포함)는 이미 보여 주는 data를 지우지 않으려고 숨긴다.
        if (ignore || silent) return;
        setError(e instanceof Error ? e : new Error(String(e)));
        setNotFound(httpStatusOf(e) === 404);
      })
      .finally(() => {
        if (!ignore) setLoading(false);
      });

    return () => {
      ignore = true;
    };
  }, [courseId, reloadKey]);

  return { data, loading, error, notFound };
}
