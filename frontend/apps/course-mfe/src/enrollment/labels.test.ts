import { describe, expect, it } from 'vitest';
import { enrollmentErrorMessage, enrollmentStatusLabel, sessionStatusLabel } from './labels';

describe('enrollmentErrorMessage', () => {
  it('기본은 서버 message를 그대로 돌려준다', () => {
    expect(enrollmentErrorMessage({ code: 'ALREADY_ENROLLED', message: '이미 신청한 회차입니다.' })).toBe(
      '이미 신청한 회차입니다.',
    );
    expect(enrollmentErrorMessage({ message: '네트워크 오류' })).toBe('네트워크 오류');
  });

  it('FORBIDDEN은 화면 문구로 바꾼다', () => {
    expect(enrollmentErrorMessage({ code: 'FORBIDDEN', message: 'Access Denied' })).toBe('권한이 없습니다.');
  });

  it('UNAUTHORIZED는 보여 주지 않는다(null)', () => {
    expect(enrollmentErrorMessage({ code: 'UNAUTHORIZED', message: '인증이 필요합니다.' })).toBeNull();
  });
});

describe('상태 라벨', () => {
  it('신청 상태와 회차 상태를 한국어로 바꾸고 모르는 값은 그대로 둔다', () => {
    expect(enrollmentStatusLabel('WAITING')).toBe('대기');
    expect(enrollmentStatusLabel('X')).toBe('X');
    expect(enrollmentStatusLabel(undefined)).toBe('');
    expect(sessionStatusLabel('CLOSED')).toBe('종료');
  });
});
