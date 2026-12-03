import type { RosterEntry } from '@eduhub/api-client';
import {
  Alert,
  Box,
  Button,
  Checkbox,
  CircularProgress,
  Link,
  Paper,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
} from '@mui/material';
import { useState } from 'react';
import { Link as RouterLink, useParams } from 'react-router-dom';
import { toApiError } from '../shared/apiError';
import ConfirmDialog from '../shared/ConfirmDialog';
import { todayString } from '../shared/date';
import { EmptyState } from '../shared/ui/EmptyState';
import { PageHeader } from '../shared/ui/PageHeader';
import { SectionHeader } from '../shared/ui/SectionHeader';
import { SessionDateBlock } from '../shared/ui/SessionDateBlock';
import { StatusChip } from '../shared/ui/StatusChip';
import { useCompleteSession } from './hooks/useCompleteSession';
import { useRoster } from './hooks/useRoster';
import { completionFailureLabel, enrollmentErrorMessage, enrollmentStatusLabel, sessionStatusLabel } from './labels';

// 회차 명단·수료 처리 (FR-08, D-36, UI-05 4절, UI-07). 관리자 전용이며 실제 차단은 서버의 401·403이 한다(D-34).

type Notice = { severity: 'success' | 'error'; text: string; failures?: string[] };

function nameOf(entry: RosterEntry): string {
  return entry.name ?? `이름 없음 (사원 ID ${entry.employeeId})`;
}

/** 실패 목록에 쓰는 이름. 명단에서 못 찾으면 사원 ID. */
function failureTarget(entry: RosterEntry | undefined, employeeId?: number): string {
  if (!entry) return `사원 ID ${employeeId}`;
  if (entry.name) return entry.employeeNo ? `${entry.name} (${entry.employeeNo})` : entry.name;
  return entry.employeeNo ?? `사원 ID ${entry.employeeId}`;
}

function BackLink() {
  return (
    <Link
      component={RouterLink}
      to="/admin"
      underline="hover"
      variant="body2"
      sx={{ color: 'text.secondary', display: 'inline-block', mb: 2 }}
    >
      ← 과정 관리로
    </Link>
  );
}

function NotFoundNotice() {
  return (
    <Box>
      <Alert severity="error" sx={{ mb: 2 }}>
        회차를 찾을 수 없습니다.
      </Alert>
      <Link component={RouterLink} to="/admin">
        과정 관리로
      </Link>
    </Box>
  );
}

export default function RosterPage() {
  const { sessionId } = useParams();
  const id = /^\d+$/.test(sessionId ?? '') ? Number(sessionId) : 0;
  if (!Number.isSafeInteger(id) || id <= 0) return <NotFoundNotice />;
  // key로 회차가 바뀌면 선택·결과 상태를 새로 시작한다.
  return <RosterContent key={id} sessionId={id} />;
}

function RosterContent({ sessionId }: { sessionId: number }) {
  const { data, loading, error, reload } = useRoster(sessionId);
  const { pending, complete } = useCompleteSession();
  const [selected, setSelected] = useState<number[]>([]);
  const [notice, setNotice] = useState<Notice | null>(null);
  const [confirmOpen, setConfirmOpen] = useState(false);

  const confirmed = data?.confirmed ?? [];
  const waiting = data?.waiting ?? [];
  const checkableIds = confirmed
    .filter((e) => e.status === 'CONFIRMED' && e.employeeId !== undefined)
    .map((e) => e.employeeId as number);
  // D-36: 시작 전 회차도 수료할 수 있으나 실수를 막으려고 확인 창을 띄운다. 문자열 비교(YYYY-MM-DD)로 충분하다.
  const notStarted = !!data?.startDate && data.startDate > todayString();
  // 처리 중이거나 수료 후 다시 불러오는 중에는 낡은 명단 위에서 다시 제출하지 못하게 막는다.
  const busy = pending || loading;
  // 실제로 제출할 인원: 선택 중 현재 확정자만. 라벨과 버튼 활성 조건도 이 값을 쓴다.
  const submitIds = selected.filter((eid) => checkableIds.includes(eid));
  const completedCount = confirmed.filter((e) => e.status === 'COMPLETED').length;
  const allChecked = checkableIds.length > 0 && checkableIds.every((eid) => selected.includes(eid));

  const toggle = (employeeId: number) =>
    setSelected((prev) => (prev.includes(employeeId) ? prev.filter((x) => x !== employeeId) : [...prev, employeeId]));
  const toggleAll = () => setSelected(allChecked ? [] : checkableIds);

  // 성공·실패 모두 결과를 보여 주고 선택을 해제한 뒤 다시 불러온다. 결과는 서버 응답 그대로 쓴다.
  const submit = async () => {
    const entries = [...confirmed, ...waiting];
    try {
      // 제출 직전에 현재 확정자만 남긴다(명단이 바뀌었을 수 있다). 남는 사람이 없으면 선택을 지운다.
      if (submitIds.length === 0) {
        setSelected([]);
        return;
      }
      const result = await complete(sessionId, submitIds);
      const failures = (result.failed ?? []).map(
        (f) =>
          `${failureTarget(
            entries.find((e) => e.employeeId === f.employeeId),
            f.employeeId,
          )}: ${completionFailureLabel(f.reason)}`,
      );
      setNotice({
        severity: failures.length > 0 ? 'error' : 'success',
        text: `${(result.completed ?? []).length}명을 수료 처리했습니다.`,
        failures,
      });
    } catch (e) {
      const text = enrollmentErrorMessage(toApiError(e));
      setNotice(text ? { severity: 'error', text } : null);
    }
    setSelected([]);
    reload();
  };

  const handleCompleteClick = () => {
    if (notStarted && submitIds.length > 0) setConfirmOpen(true);
    else void submit();
  };

  const noticeAlert = notice && (
    <Alert severity={notice.severity} sx={{ mb: 2 }} onClose={() => setNotice(null)}>
      {notice.text}
      {notice.failures && notice.failures.length > 0 && (
        <Box component="ul" aria-label="수료 실패 목록" sx={{ m: 0, pl: 2 }}>
          {notice.failures.map((text) => (
            <li key={text}>{text}</li>
          ))}
        </Box>
      )}
    </Alert>
  );

  return (
    <Box>
      {!data && <BackLink />}
      {!data && noticeAlert}

      {loading && !data ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress aria-label="불러오는 중" />
        </Box>
      ) : error ? (
        error.code === 'NOT_FOUND' ? (
          <Alert severity="error">회차를 찾을 수 없습니다.</Alert>
        ) : (
          <Alert severity="error">
            명단을 불러오지 못했습니다. ({enrollmentErrorMessage(error) ?? '로그인이 필요합니다.'})
          </Alert>
        )
      ) : data ? (
        <>
          <Box
            sx={{
              display: 'flex',
              flexDirection: { xs: 'column', sm: 'row' },
              alignItems: { sm: 'flex-start' },
              gap: { xs: 2, sm: 3 },
            }}
          >
            {data.startDate && <SessionDateBlock date={data.startDate} size="lg" />}
            <Box sx={{ flex: 1, minWidth: 0 }}>
              <PageHeader
                backTo={{ to: '/admin', label: '과정 관리로' }}
                title={data.courseTitle}
                titleAddon={
                  <StatusChip
                    tone={data.status === 'OPEN' ? 'open' : 'muted'}
                    label={sessionStatusLabel(data.status)}
                  />
                }
                meta={[
                  { label: '장소', value: data.place ?? '-' },
                  { label: '정원', value: `${data.capacity}명` },
                  { label: '확정', value: `${data.confirmedCount}명` },
                  { label: '수료', value: `${completedCount}명` },
                ]}
              />
            </Box>
          </Box>
          {noticeAlert}
          {loading && <CircularProgress size={20} aria-label="다시 불러오는 중" sx={{ mb: 1 }} />}

          <SectionHeader
            title="확정·수료"
            count={confirmed.length}
            actions={
              <Button
                variant="contained"
                onClick={handleCompleteClick}
                // D-28·D-36: 회차 상태·시작일과 관계없이 수료할 수 있다.
                disabled={busy || submitIds.length === 0}
                sx={{
                  bgcolor: 'seal.main',
                  color: '#fff',
                  '&:hover': { bgcolor: 'seal.main', filter: 'brightness(0.92)' },
                }}
              >
                선택한 {submitIds.length}명 수료 처리
              </Button>
            }
          />
          <Paper variant="outlined">
            <TableContainer>
              <Table size="small" aria-label="확정·수료 명단">
                <TableHead>
                  <TableRow>
                    <TableCell padding="checkbox">
                      <Checkbox
                        checked={allChecked}
                        indeterminate={selected.length > 0 && !allChecked}
                        disabled={checkableIds.length === 0 || busy}
                        onChange={toggleAll}
                        slotProps={{ input: { 'aria-label': '확정자 전체 선택' } }}
                      />
                    </TableCell>
                    <TableCell>이름</TableCell>
                    <TableCell>사번</TableCell>
                    <TableCell width={100}>상태</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {confirmed.length === 0 ? (
                    <TableRow>
                      <TableCell colSpan={4} align="center">
                        확정된 신청자가 없습니다.
                      </TableCell>
                    </TableRow>
                  ) : (
                    confirmed.map((entry) => {
                      const canCheck = entry.status === 'CONFIRMED' && entry.employeeId !== undefined;
                      return (
                        <TableRow key={entry.enrollmentId}>
                          <TableCell padding="checkbox">
                            <Checkbox
                              checked={canCheck && selected.includes(entry.employeeId as number)}
                              disabled={!canCheck || busy}
                              onChange={() => toggle(entry.employeeId as number)}
                              slotProps={{ input: { 'aria-label': `${nameOf(entry)} 선택` } }}
                            />
                          </TableCell>
                          <TableCell>{nameOf(entry)}</TableCell>
                          <TableCell>{entry.employeeNo ?? '-'}</TableCell>
                          <TableCell>
                            <StatusChip
                              tone={entry.status === 'CONFIRMED' ? 'confirmed' : 'completed'}
                              label={enrollmentStatusLabel(entry.status)}
                            />
                          </TableCell>
                        </TableRow>
                      );
                    })
                  )}
                </TableBody>
              </Table>
            </TableContainer>
          </Paper>

          <Box sx={{ mt: 4 }}>
            <SectionHeader title="대기" count={waiting.length} />
            {waiting.length === 0 ? (
              <EmptyState title="대기자가 없습니다" />
            ) : (
              <Paper variant="outlined">
                <TableContainer>
                  <Table size="small" aria-label="대기 명단">
                    <TableHead>
                      <TableRow>
                        <TableCell width={80}>순번</TableCell>
                        <TableCell>이름</TableCell>
                        <TableCell>사번</TableCell>
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {waiting.map((entry) => (
                        <TableRow key={entry.enrollmentId}>
                          <TableCell>{entry.waitingNumber}</TableCell>
                          <TableCell>{nameOf(entry)}</TableCell>
                          <TableCell>{entry.employeeNo ?? '-'}</TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TableContainer>
              </Paper>
            )}
          </Box>
          <ConfirmDialog
            open={confirmOpen}
            title="시작 전 회차 수료"
            message={`아직 시작하지 않은 회차입니다. ${submitIds.length}명을 수료 처리할까요?`}
            confirmLabel="수료 처리"
            confirmColor="seal"
            onClose={() => setConfirmOpen(false)}
            onConfirm={async () => {
              setConfirmOpen(false);
              await submit();
            }}
          />
        </>
      ) : null}
    </Box>
  );
}
