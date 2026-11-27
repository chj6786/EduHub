import type { MyEnrollmentResponse } from '@eduhub/api-client';
import { Box, Button, Stack, Typography } from '@mui/material';
import { createContext, useCallback, useContext, useMemo, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { Link as RouterLink, useLocation } from 'react-router-dom';
import { useAuth } from '../auth/useAuth';
import { todayString } from '../shared/date';
import { StatusChip } from '../shared/ui/StatusChip';
import { useEnroll } from './hooks/useEnroll';
import { useMyEnrollments } from './hooks/useMyEnrollments';
import { enrollmentErrorMessage } from './labels';

// 회차별 신청 버튼 (FR-04, FR-05, UI-05 4절).
// 상세 화면에는 회차가 여러 개라서, 내 신청 내역은 Provider가 한 번만 조회해 버튼들이 나눠 쓴다.

interface EnrollmentStatusValue {
  items: MyEnrollmentResponse[];
  loading: boolean;
  reload: () => void;
}

const EnrollmentStatusContext = createContext<EnrollmentStatusValue | null>(null);

export interface EnrollmentStatusProviderProps {
  children: ReactNode;
  /** 신청을 시도한 뒤(내역을 다시 불러올 때) 함께 부른다. 상세의 남은 자리를 갱신하는 데 쓴다. */
  onEnrolled?: () => void;
}

/** 로그인했을 때만 내 신청 내역을 한 번 조회해 하위 EnrollButton에 나눠 준다. */
export function EnrollmentStatusProvider({ children, onEnrolled }: EnrollmentStatusProviderProps) {
  const { user } = useAuth();
  const { data, loading, reload } = useMyEnrollments(undefined, { enabled: !!user });
  const onEnrolledRef = useRef(onEnrolled);
  onEnrolledRef.current = onEnrolled;
  const reloadAll = useCallback(() => {
    reload();
    onEnrolledRef.current?.();
  }, [reload]);
  const value = useMemo(() => ({ items: data, loading, reload: reloadAll }), [data, loading, reloadAll]);
  return <EnrollmentStatusContext.Provider value={value}>{children}</EnrollmentStatusContext.Provider>;
}

export interface EnrollButtonProps {
  sessionId: number;
  startDate: string;
  sessionStatus: string;
  courseStatus: string;
}

interface ChipInfo {
  status?: string;
  waitingNumber?: number | null;
}

function chipFor(item: ChipInfo) {
  if (item.status === 'CONFIRMED') return <StatusChip tone="confirmed" label="확정" />;
  if (item.status === 'WAITING') return <StatusChip tone="waiting" label={`대기 ${item.waitingNumber}번`} />;
  return <StatusChip tone="completed" label="수료" />;
}

// 신청 성공으로 칩이 처음 나타날 때만 한 번 재생한다. prefers-reduced-motion은 테마 전역 규칙이 끈다.
const appearSx = {
  display: 'inline-flex',
  animation: 'chip-appear 180ms ease-out',
  '@keyframes chip-appear': {
    from: { opacity: 0, transform: 'scale(0.9)' },
    to: { opacity: 1, transform: 'scale(1)' },
  },
};

/** 회차 한 줄의 신청 영역. EnrollmentStatusProvider 안에서 쓴다. */
export function EnrollButton({ sessionId, startDate, sessionStatus, courseStatus }: EnrollButtonProps) {
  const ctx = useContext(EnrollmentStatusContext);
  if (!ctx) throw new Error('EnrollButton은 EnrollmentStatusProvider 안에서만 사용할 수 있습니다.');

  const { user } = useAuth();
  const location = useLocation();
  const { pending, error, enroll } = useEnroll();
  const [success, setSuccess] = useState<string | null>(null);
  // 신청 응답을 로컬에 보관한다. 내역 재조회가 실패해도 칩을 보여 줘 중복 클릭을 막는다(칩은 내역 데이터가 우선).
  const [enrolled, setEnrolled] = useState<ChipInfo | null>(null);

  // D-30·FR-05: 시작일 ≤ 오늘이면 신청 불가(브라우저 로컬 날짜, 서버가 최종 판단)
  const closed = courseStatus === 'CLOSED' || sessionStatus === 'CLOSED' || startDate <= todayString();

  if (!user) {
    if (closed) {
      return (
        <Button size="small" disabled>
          신청 마감
        </Button>
      );
    }
    return (
      <Button
        size="small"
        variant="outlined"
        component={RouterLink}
        to="/login"
        state={{ from: location.pathname + location.search }}
      >
        로그인 후 신청
      </Button>
    );
  }

  const mine = ctx.items.find(
    (i) =>
      i.sessionId === sessionId && (i.status === 'CONFIRMED' || i.status === 'WAITING' || i.status === 'COMPLETED'),
  );

  const chip: ChipInfo | null = mine ?? enrolled;

  const handleEnroll = async () => {
    setSuccess(null);
    try {
      const result = await enroll(sessionId);
      setEnrolled({ status: result.status, waitingNumber: result.waitingNumber });
      setSuccess(
        result.status === 'WAITING' ? `대기 ${result.waitingNumber}번으로 등록되었습니다.` : '확정되었습니다.',
      );
    } catch {
      // 오류는 useEnroll의 error로 보여 준다.
    }
    ctx.reload();
  };

  // 401(UNAUTHORIZED)은 null이다(인터셉터가 로그인 화면으로 보낸다).
  const errorText = error ? enrollmentErrorMessage(error) : null;

  return (
    <Stack spacing={0.5} sx={{ alignItems: 'flex-start' }}>
      {chip ? (
        <Box sx={enrolled && !mine ? appearSx : { display: 'inline-flex' }}>{chipFor(chip)}</Box>
      ) : closed ? (
        <Button size="small" disabled>
          신청 마감
        </Button>
      ) : (
        <Button size="small" variant="contained" onClick={handleEnroll} disabled={pending || ctx.loading}>
          신청
        </Button>
      )}
      {success && (
        <Typography variant="caption" color="text.secondary" role="status">
          {success}
        </Typography>
      )}
      {errorText && (
        <Typography variant="caption" color="error" role="alert">
          {errorText}
        </Typography>
      )}
    </Stack>
  );
}
