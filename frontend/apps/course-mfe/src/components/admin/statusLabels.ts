/** 과정·회차 상태 표시 이름. 두 상태(OPEN, CLOSED)의 값이 같다. */
export const STATUS_LABELS: Record<string, string> = {
  OPEN: '운영중',
  CLOSED: '종료',
};

/** 운영중은 outlineSuccess, 종료는 neutral (UI-06). */
export function statusTone(status?: string): 'outlineSuccess' | 'neutral' {
  return status === 'OPEN' ? 'outlineSuccess' : 'neutral';
}
