import type { MyEnrollmentResponse } from '@eduhub/api-client';
import { useCallback, useEffect, useRef, useState } from 'react';
import { enrollmentApi } from '../../api/enrollmentApi';
import { ApiError, toApiError } from '../../shared/apiError';

export type EnrollmentStatusFilter = 'CONFIRMED' | 'WAITING' | 'CANCELLED' | 'COMPLETED';

export interface UseMyEnrollmentsOptions {
  /** false면 조회하지 않는다(로그인 전 등). 기본 true. */
  enabled?: boolean;
}

export interface UseMyEnrollmentsResult {
  data: MyEnrollmentResponse[];
  loading: boolean;
  error: ApiError | null;
  /** 같은 필터로 다시 조회한다. */
  reload: () => void;
}

/** 내 신청 내역 조회 (FR-07). status를 바꾸면 다시 조회하고, 늦게 도착한 이전 응답은 버린다. */
export function useMyEnrollments(
  status?: EnrollmentStatusFilter,
  options: UseMyEnrollmentsOptions = {},
): UseMyEnrollmentsResult {
  const enabled = options.enabled ?? true;
  const [data, setData] = useState<MyEnrollmentResponse[]>([]);
  const [error, setError] = useState<ApiError | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  // 응답(성공·실패)을 받은 조회 키. 현재 키와 다르면 아직 응답을 받지 못한 것이라 loading이다.
  const [settledKey, setSettledKey] = useState<string | null>(null);
  const latest = useRef(0);
  const currentKey = `${status ?? ''}|${reloadKey}`;

  useEffect(() => {
    const id = ++latest.current;
    if (!enabled) {
      setData([]);
      setError(null);
      setSettledKey(null);
      return undefined;
    }
    setError(null);

    enrollmentApi
      .myEnrollments({ status })
      .then((response) => {
        if (id === latest.current) setData(response.data);
      })
      .catch((e: unknown) => {
        if (id === latest.current) setError(toApiError(e));
      })
      .finally(() => {
        if (id === latest.current) setSettledKey(currentKey);
      });

    return () => {
      // 언마운트·필터 변경 시 진행 중이던 요청을 무효로 만든다.
      latest.current++;
    };
    // currentKey는 status·reloadKey에서 파생되므로 의존성에 이미 포함돼 있다.
  }, [status, enabled, reloadKey]);

  const reload = useCallback(() => setReloadKey((k) => k + 1), []);

  // status를 바꾸면 새 응답이 올 때까지 이전 data를 유지한다(깜빡임 방지). 호출하는 쪽은 loading을 보고 처리한다.
  return { data: enabled ? data : [], loading: enabled && settledKey !== currentKey, error, reload };
}
