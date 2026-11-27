import type { MyEnrollmentResponseSessionStatusEnum, MyEnrollmentResponseStatusEnum } from '@eduhub/api-client';

/** 신청 상태 라벨 (FR-04~07). */
export const ENROLLMENT_STATUS_LABELS: Record<MyEnrollmentResponseStatusEnum, string> = {
  CONFIRMED: '확정',
  WAITING: '대기',
  CANCELLED: '취소',
  COMPLETED: '수료',
};

/** 회차 상태 라벨. */
export const SESSION_STATUS_LABELS: Record<MyEnrollmentResponseSessionStatusEnum, string> = {
  OPEN: '모집 중',
  CLOSED: '종료',
};

/**
 * 오류 문구: 기본은 서버 message, 403(FORBIDDEN)만 화면 문구 (UI-05 4절).
 * 401(UNAUTHORIZED)은 인터셉터가 로그인 화면으로 보내므로 null을 돌려준다(보여 주지 않는다).
 */
export function enrollmentErrorMessage(error: { code?: string; message: string }): string | null {
  if (error.code === 'UNAUTHORIZED') return null;
  return error.code === 'FORBIDDEN' ? '권한이 없습니다.' : error.message;
}

export function enrollmentStatusLabel(status?: string): string {
  return (status && (ENROLLMENT_STATUS_LABELS as Record<string, string>)[status]) || status || '';
}

export function sessionStatusLabel(status?: string): string {
  return (status && (SESSION_STATUS_LABELS as Record<string, string>)[status]) || status || '';
}

/** 수료 처리 실패 사유 라벨 (FR-08). 모르는 값은 원문을 그대로 쓴다. */
export const COMPLETION_FAILURE_LABELS: Record<string, string> = {
  NOT_ENROLLED: '유효한 신청 없음',
  WAITING: '대기 중',
  ALREADY_COMPLETED: '이미 수료',
};

export function completionFailureLabel(reason?: string): string {
  return (reason && COMPLETION_FAILURE_LABELS[reason]) || reason || '사유 없음';
}
