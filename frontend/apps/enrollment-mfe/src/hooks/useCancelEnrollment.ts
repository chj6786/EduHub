import type { EnrollmentResponse } from '@eduhub/api-client';
import { useCallback, useEffect, useRef, useState } from 'react';
import { enrollmentApi } from '../../api/enrollmentApi';
import { ApiError, toApiError } from '../../shared/apiError';

export interface UseCancelEnrollmentResult {
  /** 취소 요청이 진행 중이면 true. */
  pending: boolean;
  /** 마지막 취소의 오류. 새로 취소하거나 reset하면 지워진다. */
  error: ApiError | null;
  /** 신청을 취소한다. 실패하면 ApiError를 던진다. */
  cancel: (enrollmentId: number) => Promise<EnrollmentResponse>;
  reset: () => void;
}

// useEnroll과 구조가 같다. 로직을 바꿀 때는 다른 쪽도 함께 고친다.
/** 수강 신청 취소 (FR-06). 화면 컴포넌트는 enrollmentApi 대신 이 훅을 쓴다. */
export function useCancelEnrollment(): UseCancelEnrollmentResult {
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

  const cancel = useCallback(async (enrollmentId: number) => {
    const id = ++callId.current;
    setPending(true);
    setError(null);
    try {
      return (await enrollmentApi.cancel({ enrollmentId })).data;
    } catch (e) {
      const apiError = toApiError(e);
      if (mounted.current && id === callId.current) setError(apiError);
      throw apiError;
    } finally {
      if (mounted.current && id === callId.current) setPending(false);
    }
  }, []);

  const reset = useCallback(() => setError(null), []);

  return { pending, error, cancel, reset };
}
