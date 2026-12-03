import { describe, expect, it } from 'vitest';
import { formatKoreanDate, todayString } from './date';

describe('formatKoreanDate', () => {
  it('날짜를 요일과 함께 표시한다', () => {
    expect(formatKoreanDate('2026-12-10')).toBe('2026.12.10 (목)');
  });
});

describe('todayString (Asia/Seoul 기준)', () => {
  it('UTC 15:30은 KST로 다음 날이다', () => {
    expect(todayString(new Date('2026-11-27T15:30:00Z'))).toBe('2026-11-28');
  });

  it('UTC 14:59는 KST로 같은 날이다', () => {
    expect(todayString(new Date('2026-11-27T14:59:00Z'))).toBe('2026-11-27');
  });
});
