/**
 * 오늘 날짜(YYYY-MM-DD)를 Asia/Seoul 기준으로 돌려준다.
 * 서버 Clock이 Asia/Seoul이라 신청 마감·취소·수료 판정(FR-05, D-19, D-24, D-30)을 서버와 맞추기 위해
 * 브라우저 시간대를 쓰지 않는다. toISOString()은 UTC라 한국 오전 9시 전에는 어제가 된다.
 */
const SEOUL_DATE_FORMAT = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
});

export function todayString(now: Date = new Date()): string {
  const parts: Record<string, string> = {};
  SEOUL_DATE_FORMAT.formatToParts(now).forEach((p) => {
    parts[p.type] = p.value;
  });
  return `${parts.year}-${parts.month}-${parts.day}`;
}

const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토'];

/** 'YYYY-MM-DD'를 '2026.12.10 (목)' 형식으로 바꾼다. 형식이 다르면 원본을 그대로 돌려준다. */
export function formatKoreanDate(yyyyMmDd?: string): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(yyyyMmDd ?? '');
  if (!m) return yyyyMmDd ?? '';
  const day = new Date(Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3]))).getUTCDay();
  return `${m[1]}.${m[2]}.${m[3]} (${WEEKDAYS[day]})`;
}
