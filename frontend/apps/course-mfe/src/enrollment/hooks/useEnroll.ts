import type { EnrollmentResponse } from '@eduhub/api-client';
import { useCallback, useEffect, useRef, useState } from 'react';
import { enrollmentApi } from '../../api/enrollmentApi';
import { ApiError, toApiError } from '../../shared/apiError';

export interface UseEnrollResult {
  /** 신청 요청이 진행 중이면 true. 버튼을 막는 데 쓴다. */
  pending: boolean;
  /** 마지막 신청의 오류. 새로 신청하거나 reset하면 지워진다. */
  error: ApiError | null;
  /** 신청한다. 응답의 status는 CONFIRMED 또는 WAITING(waitingNumber 포함). 실패하면 ApiError를 던진다. */
  enroll: (sessionId: number) => Promise<EnrollmentResponse>;
  reset: () => void;
}

// useCancelEnrollment와 구조가 같다. 로직을 바꿀 때는 다른 쪽도 함께 고친다.
/** 수강 신청 (FR-04, FR-05). 화면 컴포넌트는 enrollmentApi 대신 이 훅을 쓴다. */
export function useEnroll(): UseEnrollResult {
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

  const enroll = useCallback(async (sessionId: number) => {
    const id = ++callId.current;
    setPending(true);
    setError(null);
    try {
      return (await enrollmentApi.enroll({ sessionId })).data;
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

  return { pending, error, enroll, reset };
}
