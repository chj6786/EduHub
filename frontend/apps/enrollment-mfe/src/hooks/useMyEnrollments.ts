import type { MyEnrollmentResponse } from '@eduhub/api-client';
import { useCallback, useEffect, useRef, useState } from 'react';
import { enrollmentApi } from '../../api/enrollmentApi';
import { useAuth } from '../../auth/useAuth';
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
  const { user } = useAuth();
  const userId = user?.id ?? null;
  // 어느 사용자의 값인지 userId와 함께 저장한다. 반환할 때 현재 사용자와 다르면 걸러 낸다(D-31, 다른 사용자 내역 노출 방지).
  const [data, setData] = useState<{ userId: typeof userId; value: MyEnrollmentResponse[] } | null>(null);
  const [error, setError] = useState<{ userId: typeof userId; value: ApiError } | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  // 조회 키(userId|status|reloadKey)가 바뀔 때마다 epoch를 올린다. A→B→A로 돌아와도 epoch가 달라 새 응답 전까지 loading이다.
  const currentKey = `${userId ?? ''}|${status ?? ''}|${reloadKey}`;
  const [tracked, setTracked] = useState({ key: currentKey, epoch: 0 });
  // 응답(성공·실패)을 받은 마지막 epoch. 조회하지 않는 동안은 -1.
  const [settledEpoch, setSettledEpoch] = useState(-1);
  const latest = useRef(0);

  let epoch = tracked.epoch;
  if (tracked.key !== currentKey) {
    // 렌더 중 상태 보정: 키가 바뀐 바로 그 렌더에서 epoch를 올리고 다른 사용자의 값을 지운다. 보정 뒤 키가 같아져 수렴한다.
    epoch = tracked.epoch + 1;
    setTracked({ key: currentKey, epoch });
    if (data && data.userId !== userId) setData(null);
    if (error && error.userId !== userId) setError(null);
  }

  useEffect(() => {
    const id = ++latest.current;
    if (!enabled) {
      setData(null);
      setError(null);
      setSettledEpoch(-1);
      return undefined;
    }
    setError(null);

    enrollmentApi
      .myEnrollments({ status })
      .then((response) => {
        if (id === latest.current) setData({ userId, value: response.data });
      })
      .catch((e: unknown) => {
        if (id === latest.current) setError({ userId, value: toApiError(e) });
      })
      .finally(() => {
        if (id === latest.current) setSettledEpoch(epoch);
      });

    return () => {
      // 언마운트·키 변경 시 진행 중이던 요청을 무효로 만든다.
      latest.current++;
    };
    // epoch는 userId·status·reloadKey 변경과 같은 렌더에서 갱신되므로 의존성에 이미 반영돼 있다.
  }, [userId, status, enabled, reloadKey]);

  const reload = useCallback(() => setReloadKey((k) => k + 1), []);

  // status만 바뀌면 새 응답이 올 때까지 이전 data를 유지한다(깜빡임 방지). 사용자가 바뀌면 첫 렌더부터 거른다.
  return {
    data: enabled && data?.userId === userId ? data.value : [],
    loading: enabled && settledEpoch !== epoch,
    error: enabled && error?.userId === userId ? error.value : null,
    reload,
  };
}
