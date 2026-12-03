import type { CourseDetailResponse, SessionResponse } from '@eduhub/api-client';
import { Alert, Box, Button, CircularProgress, Paper, SvgIcon, Typography } from '@mui/material';
import type { ReactNode } from 'react';
import { STATUS_LABELS } from '../constants/status';
import { useCourseDetail } from '../hooks/useCourseDetail';
import { EmptyState } from '../shared/ui/EmptyState';
import { PageHeader } from '../shared/ui/PageHeader';
import { SectionHeader } from '../shared/ui/SectionHeader';
import { SessionDateBlock } from '../shared/ui/SessionDateBlock';
import { StatusChip } from '../shared/ui/StatusChip';

export interface CourseDetailPageProps {
  courseId: number;
  onBack: () => void;
  /** 회차 줄마다 오른쪽에 그릴 내용. 신청 기능은 enrollment/가 App.tsx에서 꽂는다(D-31). 없으면 그리지 않는다. */
  renderSessionAction?: (session: SessionResponse, course: CourseDetailResponse) => ReactNode;
  /** 값이 바뀌면 상세를 조용히 다시 불러온다(화면은 그대로 두고 데이터만 갱신). 신청 뒤 남은 자리 갱신에 쓴다. */
  reloadKey?: number;
}

/** 과정 상세와 회차 화면 (FR-02). 데이터는 useCourseDetail로만 가져온다. */
export default function CourseDetailPage({
  courseId,
  onBack,
  renderSessionAction,
  reloadKey = 0,
}: CourseDetailPageProps) {
  const { data, loading, error, notFound } = useCourseDetail(courseId, reloadKey);
  const sessions = data?.sessions ?? [];

  return (
    <>
      {/* PageHeader의 뒤로 링크와 같은 모양의 버튼(이동은 onBack이 정한다). */}
      <Button
        onClick={onBack}
        variant="text"
        disableRipple
        sx={{
          color: 'text.secondary',
          display: 'inline-flex',
          alignItems: 'center',
          mb: 1.5,
          p: 0,
          minWidth: 0,
          fontWeight: 400,
          fontSize: 14,
          '&:hover': { bgcolor: 'transparent', textDecoration: 'underline' },
        }}
      >
        <SvgIcon aria-hidden sx={{ fontSize: 16, mr: 0.25 }} viewBox="0 0 24 24">
          <path d="M15.4 6.4 14 5l-7 7 7 7 1.4-1.4L9.8 12z" />
        </SvgIcon>
        과정 목록으로
      </Button>

      {loading ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress aria-label="불러오는 중" />
        </Box>
      ) : notFound ? (
        <Alert severity="warning">과정을 찾을 수 없습니다.</Alert>
      ) : error ? (
        <Alert severity="error">과정 정보를 불러오지 못했습니다. ({error.message})</Alert>
      ) : (
        data && (
          <>
            <PageHeader
              title={data.title ?? ''}
              titleAddon={
                <StatusChip
                  tone={data.status === 'OPEN' ? 'open' : 'muted'}
                  label={STATUS_LABELS[data.status ?? ''] ?? data.status ?? ''}
                />
              }
              meta={[
                { label: '분류', value: data.category },
                { label: '회차', value: `${sessions.length}개` },
              ]}
              description={data.description && <Box sx={{ whiteSpace: 'pre-line' }}>{data.description}</Box>}
            />

            <SectionHeader title="회차" count={sessions.length} />
            {sessions.length === 0 ? (
              <EmptyState title="등록된 회차가 없습니다." />
            ) : (
              <Paper component="ul" sx={{ listStyle: 'none', m: 0, p: 0 }}>
                {sessions.map((session) => (
                  <Box
                    component="li"
                    key={session.id}
                    sx={{
                      display: 'flex',
                      flexWrap: { xs: 'wrap', sm: 'nowrap' },
                      alignItems: 'center',
                      gap: 2,
                      p: 2,
                      '&:not(:last-child)': { borderBottom: '1px solid', borderColor: 'divider' },
                    }}
                  >
                    <SessionDateBlock date={session.startDate ?? ''} size="md" />
                    <Box sx={{ flex: 1, minWidth: 0 }}>
                      <Typography sx={{ fontWeight: 600 }}>{session.place}</Typography>
                      <Typography variant="body2" color="text.secondary" sx={{ mt: 0.25, mb: 0.75 }}>
                        {`정원 ${session.capacity}명, `}
                        {session.remainingSeats === 0 ? (
                          <Box component="span" sx={{ color: 'error.main', fontWeight: 600 }}>
                            남은 자리 없음
                          </Box>
                        ) : (
                          `남은 자리 ${session.remainingSeats}`
                        )}
                      </Typography>
                      <StatusChip
                        tone={session.status === 'OPEN' ? 'open' : 'muted'}
                        label={STATUS_LABELS[session.status ?? ''] ?? session.status ?? ''}
                      />
                    </Box>
                    {renderSessionAction && (
                      <Box sx={{ flexShrink: 0, width: { xs: '100%', sm: 'auto' } }}>
                        {renderSessionAction(session, data)}
                      </Box>
                    )}
                  </Box>
                ))}
              </Paper>
            )}
          </>
        )
      )}
    </>
  );
}
