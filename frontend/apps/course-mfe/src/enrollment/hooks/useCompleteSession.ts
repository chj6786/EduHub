import type { CompletionResult } from '@eduhub/api-client';
import { useCallback, useEffect, useRef, useState } from 'react';
import { enrollmentAdminApi } from '../../api/enrollmentAdminApi';
import { ApiError, toApiError } from '../../shared/apiError';

export interface UseCompleteSessionResult {
  /** 수료 처리 요청이 진행 중이면 true. */
  pending: boolean;
  /** 마지막 요청의 오류(403·409 등). 새로 호출하거나 reset하면 지워진다. */
  error: ApiError | null;
  /** 수료 처리한다. 서버 결과(completed, failed)를 가공하지 않고 돌려준다. 요청 전체가 실패하면 ApiError를 던진다. */
  complete: (sessionId: number, employeeIds: number[]) => Promise<CompletionResult>;
  reset: () => void;
}

// useEnroll과 구조가 같다. 로직을 바꿀 때는 다른 쪽도 함께 고친다.
/** 회차 수료 처리 (FR-08). 화면 컴포넌트는 enrollmentAdminApi 대신 이 훅을 쓴다. */
export function useCompleteSession(): UseCompleteSessionResult {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);
  const callId = useRef(0);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  const complete = useCallback(async (sessionId: number, employeeIds: number[]) => {
    const id = ++callId.current;
    setPending(true);
    setError(null);
    try {
      return (await enrollmentAdminApi.complete({ sessionId, completionRequest: { employeeIds } })).data;
    } catch (e) {
      const apiError = toApiError(e);
      // 더 늦게 시작한 호출이 있으면 이 호출의 상태 갱신은 버린다.
      if (mounted.current && id === callId.current) setError(apiError);
      throw apiError;
    } finally {
      if (mounted.current && id === callId.current) setPending(false);
    }
  }, []);

  const reset = useCallback(() => setError(null), []);

  return { pending, error, complete, reset };
}
