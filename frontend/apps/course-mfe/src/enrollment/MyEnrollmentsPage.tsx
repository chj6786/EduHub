import type { MyEnrollmentResponse } from '@eduhub/api-client';
import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Link,
  Paper,
  ToggleButton,
  ToggleButtonGroup,
  Typography,
} from '@mui/material';
import { useState } from 'react';
import { Link as RouterLink, useSearchParams } from 'react-router-dom';
import ConfirmDialog from '../shared/ConfirmDialog';
import { toApiError } from '../shared/apiError';
import { todayString } from '../shared/date';
import { EmptyState } from '../shared/ui/EmptyState';
import { PageHeader } from '../shared/ui/PageHeader';
import { SessionDateBlock } from '../shared/ui/SessionDateBlock';
import { StatusChip } from '../shared/ui/StatusChip';
import { useCancelEnrollment } from './hooks/useCancelEnrollment';
import { useMyEnrollments } from './hooks/useMyEnrollments';
import type { EnrollmentStatusFilter } from './hooks/useMyEnrollments';
import { ENROLLMENT_STATUS_LABELS, enrollmentErrorMessage, enrollmentStatusLabel, sessionStatusLabel } from './labels';

// 내 신청 내역 (FR-06, FR-07, UI-05 4절). 상태 필터는 URL 쿼리 ?status= 로 둔다(새로고침·공유해도 유지).

const FILTERS: EnrollmentStatusFilter[] = ['CONFIRMED', 'WAITING', 'CANCELLED', 'COMPLETED'];

function parseFilter(value: string | null): EnrollmentStatusFilter | undefined {
  return FILTERS.find((f) => f === value);
}

function canCancel(item: MyEnrollmentResponse): boolean {
  return (
    (item.status === 'CONFIRMED' || item.status === 'WAITING') &&
    item.sessionStatus === 'OPEN' &&
    !!item.sessionStartDate &&
    item.sessionStartDate > todayString()
  );
}

type Notice = { severity: 'success' | 'error'; text: string };

export default function MyEnrollmentsPage() {
  const [params, setParams] = useSearchParams();
  const status = parseFilter(params.get('status'));
  const { data, loading, error, reload } = useMyEnrollments(status);
  const { cancel } = useCancelEnrollment();
  const [target, setTarget] = useState<MyEnrollmentResponse | null>(null);
  const [notice, setNotice] = useState<Notice | null>(null);

  const handleFilter = (_: unknown, value: EnrollmentStatusFilter | 'ALL' | null) => {
    if (value === null) return;
    setNotice(null);
    setParams(value === 'ALL' ? {} : { status: value }, { replace: true });
  };

  // 성공·실패 모두 메시지를 띄우고 다시 불러온다. 실패 사유는 서버 message.
  const handleConfirmCancel = async () => {
    if (!target || target.enrollmentId === undefined) return;
    try {
      await cancel(target.enrollmentId);
      setNotice({ severity: 'success', text: '신청을 취소했습니다.' });
    } catch (e) {
      const text = enrollmentErrorMessage(toApiError(e));
      setNotice(text ? { severity: 'error', text } : null);
    }
    setTarget(null);
    reload();
  };

  return (
    <>
      <PageHeader title="내 신청 내역" />

      <ToggleButtonGroup
        exclusive
        size="small"
        value={status ?? 'ALL'}
        onChange={handleFilter}
        aria-label="상태 필터"
        sx={{
          mb: 2,
          flexWrap: 'wrap',
          bgcolor: 'background.paper',
          '& .MuiToggleButton-root': {
            px: 2,
            color: 'text.primary',
            '&.Mui-selected, &.Mui-selected:hover': { bgcolor: 'primary.main', color: '#fff' },
          },
        }}
      >
        <ToggleButton value="ALL">전체</ToggleButton>
        {FILTERS.map((f) => (
          <ToggleButton key={f} value={f}>
            {ENROLLMENT_STATUS_LABELS[f]}
          </ToggleButton>
        ))}
      </ToggleButtonGroup>

      {notice && (
        <Alert severity={notice.severity} sx={{ mb: 2 }} onClose={() => setNotice(null)}>
          {notice.text}
        </Alert>
      )}

      {loading ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress aria-label="불러오는 중" />
        </Box>
      ) : error ? (
        <Alert severity="error">신청 내역을 불러오지 못했습니다. ({error.message})</Alert>
      ) : data.length === 0 ? (
        <EmptyState
          title="신청 내역이 없습니다."
          action={
            <Button variant="contained" component={RouterLink} to="/courses">
              교육과정 둘러보기
            </Button>
          }
        />
      ) : (
        <Paper component="ul" sx={{ listStyle: 'none', m: 0, p: 0 }}>
          {data.map((item) => (
            <Box
              component="li"
              key={item.enrollmentId}
              sx={{
                display: 'flex',
                flexWrap: { xs: 'wrap', sm: 'nowrap' },
                alignItems: 'center',
                gap: 2,
                p: 2,
                '&:not(:last-child)': { borderBottom: '1px solid', borderColor: 'divider' },
              }}
            >
              <SessionDateBlock date={item.sessionStartDate ?? ''} size="md" />
              <Box sx={{ flex: 1, minWidth: 0 }}>
                <Link
                  component={RouterLink}
                  to={`/courses/${item.courseId}`}
                  underline="hover"
                  sx={{ fontWeight: 600, color: 'text.primary', '&:hover': { color: 'primary.main' } }}
                >
                  {item.courseTitle}
                </Link>
                {item.sessionStatus === 'CLOSED' && (
                  <Typography component="span" variant="caption" color="text.secondary" sx={{ ml: 1 }}>
                    ({sessionStatusLabel(item.sessionStatus)})
                  </Typography>
                )}
                <Typography variant="body2" color="text.secondary" sx={{ mt: 0.25 }}>
                  {item.sessionPlace}
                </Typography>
              </Box>
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5, flexShrink: 0 }}>
                <StatusChip
                  tone={
                    item.status === 'CONFIRMED'
                      ? 'confirmed'
                      : item.status === 'WAITING'
                        ? 'waiting'
                        : item.status === 'COMPLETED'
                          ? 'completed'
                          : 'muted'
                  }
                  label={
                    item.status === 'WAITING'
                      ? `${enrollmentStatusLabel(item.status)} ${item.waitingNumber}번`
                      : enrollmentStatusLabel(item.status)
                  }
                />
                {canCancel(item) && (
                  <Button size="small" variant="outlined" color="error" onClick={() => setTarget(item)}>
                    취소
                  </Button>
                )}
              </Box>
            </Box>
          ))}
        </Paper>
      )}

      <ConfirmDialog
        open={target !== null}
        title="신청 취소"
        message={`'${target?.courseTitle ?? ''}' 신청을 취소할까요? 확정자가 취소하면 대기 1순위가 자동 확정됩니다.`}
        confirmLabel="신청 취소"
        onConfirm={handleConfirmCancel}
        onClose={() => setTarget(null)}
      />
    </>
  );
}
