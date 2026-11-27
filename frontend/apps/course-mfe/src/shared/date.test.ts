import { describe, expect, it } from 'vitest';
import { todayString } from './date';

describe('todayString (Asia/Seoul 기준)', () => {
  it('UTC 15:30은 KST로 다음 날이다', () => {
    expect(todayString(new Date('2026-11-27T15:30:00Z'))).toBe('2026-11-28');
  });

  it('UTC 14:59는 KST로 같은 날이다', () => {
    expect(todayString(new Date('2026-11-27T14:59:00Z'))).toBe('2026-11-27');
  });
});
