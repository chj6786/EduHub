import type { CourseDetailResponse, SessionResponse } from '@eduhub/api-client';
import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Paper,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
} from '@mui/material';
import type { ReactNode } from 'react';
import { STATUS_LABELS } from '../constants/status';
import { useCourseDetail } from '../hooks/useCourseDetail';
import { formatKoreanDate } from '../shared/date';
import { EmptyState } from '../shared/ui/EmptyState';
import { PageHeader } from '../shared/ui/PageHeader';
import { SectionHeader } from '../shared/ui/SectionHeader';
import { StatusChip } from '../shared/ui/StatusChip';

export interface CourseDetailPageProps {
  courseId: number;
  onBack: () => void;
  /** 회차 행마다 "신청" 열에 그릴 내용. 신청 기능은 enrollment/가 App.tsx에서 꽂는다(D-31). 없으면 열을 만들지 않는다. */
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
      <Button
        onClick={onBack}
        size="small"
        sx={{ color: 'text.secondary', mb: 1, ml: -1, display: 'flex', fontWeight: 400 }}
      >
        ← 과정 목록으로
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
              overline={data.category}
              title={
                <Box component="span" sx={{ display: 'inline-flex', alignItems: 'center', gap: 1.5, flexWrap: 'wrap' }}>
                  {data.title}
                  <StatusChip
                    tone={data.status === 'OPEN' ? 'outlineSuccess' : 'neutral'}
                    label={STATUS_LABELS[data.status ?? ''] ?? data.status ?? ''}
                  />
                </Box>
              }
              subtitle={data.description && <Box sx={{ whiteSpace: 'pre-line' }}>{data.description}</Box>}
            />

            <SectionHeader title="회차" count={sessions.length} />
            {sessions.length === 0 ? (
              <EmptyState title="등록된 회차가 없습니다." />
            ) : (
              <TableContainer component={Paper}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell width={120}>시작일</TableCell>
                      <TableCell>장소</TableCell>
                      <TableCell width={80} align="right">
                        정원
                      </TableCell>
                      <TableCell width={100} align="right">
                        남은 자리
                      </TableCell>
                      <TableCell width={100}>상태</TableCell>
                      {renderSessionAction && <TableCell width={160}>신청</TableCell>}
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {sessions.map((session) => (
                      <TableRow key={session.id}>
                        <TableCell sx={{ whiteSpace: 'nowrap' }}>{formatKoreanDate(session.startDate)}</TableCell>
                        <TableCell>{session.place}</TableCell>
                        <TableCell align="right">{session.capacity}</TableCell>
                        <TableCell
                          align="right"
                          sx={session.remainingSeats === 0 ? { color: 'error.main', fontWeight: 700 } : undefined}
                        >
                          {session.remainingSeats}
                        </TableCell>
                        <TableCell>
                          <StatusChip
                            tone={session.status === 'OPEN' ? 'outlineSuccess' : 'neutral'}
                            label={STATUS_LABELS[session.status ?? ''] ?? session.status ?? ''}
                          />
                        </TableCell>
                        {renderSessionAction && <TableCell>{renderSessionAction(session, data)}</TableCell>}
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            )}
          </>
        )
      )}
    </>
  );
}
