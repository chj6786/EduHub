import type { RosterResponse } from '@eduhub/api-client';
import { useCallback, useEffect, useRef, useState } from 'react';
import { enrollmentAdminApi } from '../../api/enrollmentAdminApi';
import { ApiError, toApiError } from '../../shared/apiError';

export interface UseRosterResult {
  /** 회차 명단. 아직 받지 못했거나 실패했으면 null. */
  data: RosterResponse | null;
  loading: boolean;
  /** 조회 실패. 권한이 없으면 code가 FORBIDDEN인 ApiError(403)다. */
  error: ApiError | null;
  /** 같은 회차를 다시 조회한다. */
  reload: () => void;
}

/** 회차 명단 조회 (FR-08). sessionId를 바꾸면 다시 조회하고, 늦게 도착한 이전 응답은 버린다. */
export function useRoster(sessionId: number): UseRosterResult {
  // 어느 회차의 값인지 sessionId와 함께 저장한다. 반환할 때 현재 sessionId와 다르면 걸러 낸다.
  const [data, setData] = useState<{ sessionId: number; value: RosterResponse } | null>(null);
  const [error, setError] = useState<{ sessionId: number; value: ApiError } | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  // 조회 키(sessionId|reloadKey)가 바뀔 때마다 epoch를 올린다. 같은 회차로 돌아와도 epoch가 달라지므로 새 응답 전까지 loading이다.
  const currentKey = `${sessionId}|${reloadKey}`;
  const [tracked, setTracked] = useState({ key: currentKey, epoch: 0 });
  // 응답(성공·실패)을 받은 마지막 epoch
  const [settledEpoch, setSettledEpoch] = useState(-1);
  const latest = useRef(0);

  let epoch = tracked.epoch;
  if (tracked.key !== currentKey) {
    // 렌더 중 상태 보정: 키가 바뀐 바로 그 렌더에서 다른 회차의 값을 지우고 epoch를 올린다(React가 곧바로 다시 렌더한다).
    epoch = tracked.epoch + 1;
    setTracked({ key: currentKey, epoch });
    if (data && data.sessionId !== sessionId) setData(null);
    if (error && error.sessionId !== sessionId) setError(null);
  }

  useEffect(() => {
    const id = ++latest.current;
    setError(null);

    enrollmentAdminApi
      .roster({ sessionId })
      .then((response) => {
        if (id === latest.current) setData({ sessionId, value: response.data });
      })
      .catch((e: unknown) => {
        if (id === latest.current) {
          // 실패하면 같은 회차여도 명단을 비운다(수료 처리 후 reload 실패 시 낡은 명단 위에서 다시 처리하는 것을 막는다).
          setData(null);
          setError({ sessionId, value: toApiError(e) });
        }
      })
      .finally(() => {
        if (id === latest.current) setSettledEpoch(epoch);
      });

    return () => {
      // 언마운트·sessionId 변경 시 진행 중이던 요청을 무효로 만든다.
      latest.current++;
    };
    // epoch는 sessionId·reloadKey 변경과 같은 렌더에서 갱신되므로 의존성에 이미 반영돼 있다.
  }, [sessionId, reloadKey]);

  const reload = useCallback(() => setReloadKey((k) => k + 1), []);

  // 이전 회차의 값은 effect가 돌기 전 첫 렌더에서도 새지 않게 여기서 거른다. 같은 회차 reload 중에는 기존 명단을 유지한다.
  return {
    data: data?.sessionId === sessionId ? data.value : null,
    loading: settledEpoch !== epoch,
    error: error?.sessionId === sessionId ? error.value : null,
    reload,
  };
}
