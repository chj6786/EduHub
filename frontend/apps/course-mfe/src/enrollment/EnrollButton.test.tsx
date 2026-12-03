import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useAuth } from '../auth/useAuth';
import { ApiError } from '../shared/apiError';
import { todayString } from '../shared/date';
import { EnrollButton, EnrollmentStatusProvider } from './EnrollButton';
import { useEnroll } from './hooks/useEnroll';
import { useMyEnrollments } from './hooks/useMyEnrollments';

vi.mock('../auth/useAuth', () => ({ useAuth: vi.fn() }));
vi.mock('./hooks/useEnroll', () => ({ useEnroll: vi.fn() }));
vi.mock('./hooks/useMyEnrollments', () => ({ useMyEnrollments: vi.fn() }));

const FUTURE = '2099-01-01';
const reload = vi.fn();
const enrollFn = vi.fn();

function LoginProbe() {
  const loc = useLocation();
  return <div>from={(loc.state as { from?: string } | null)?.from}</div>;
}

function setup(props: Partial<React.ComponentProps<typeof EnrollButton>> = {}, url = '/courses/7?tab=1') {
  return render(
    <MemoryRouter initialEntries={[url]}>
      <LoginProbe />
      <EnrollmentStatusProvider>
        <EnrollButton sessionId={10} startDate={FUTURE} sessionStatus="OPEN" courseStatus="OPEN" {...props} />
      </EnrollmentStatusProvider>
    </MemoryRouter>,
  );
}

function login(loggedIn: boolean) {
  vi.mocked(useAuth).mockReturnValue({
    user: loggedIn ? { id: 1, employeeNo: 'E1001', name: '김사원', role: 'USER' } : null,
    status: loggedIn ? 'authenticated' : 'anonymous',
    expired: false,
    login: vi.fn(),
    logout: vi.fn(),
  });
}

function items(data: Array<Record<string, unknown>>, loading = false) {
  vi.mocked(useMyEnrollments).mockReturnValue({ data: data as never, loading, error: null, reload });
}

describe('EnrollButton', () => {
  beforeEach(() => {
    reload.mockReset();
    enrollFn.mockReset();
    vi.mocked(useMyEnrollments).mockReset();
    vi.mocked(useEnroll).mockReturnValue({ pending: false, error: null, enroll: enrollFn, reset: vi.fn() });
    items([]);
  });

  it('로그인 전에는 로그인 링크를 보여 주고 현재 주소를 from으로 넘긴다', async () => {
    login(false);
    setup();

    const link = screen.getByRole('link', { name: '로그인 후 신청' });
    expect(link).toHaveAttribute('href', '/login');
    expect(vi.mocked(useMyEnrollments)).toHaveBeenCalledWith(undefined, { enabled: false });
    await userEvent.click(link);
    expect(screen.getByText('from=/courses/7?tab=1')).toBeInTheDocument();
  });

  it.each([
    ['과정이 종료', { courseStatus: 'CLOSED' }],
    ['회차가 종료', { sessionStatus: 'CLOSED' }],
    ['시작일이 오늘', { startDate: todayString() }],
    ['시작일이 과거', { startDate: '2000-01-01' }],
  ])('%s면 비활성 "신청 마감"을 보여 준다', (_name, props) => {
    login(true);
    setup(props);
    expect(screen.getByRole('button', { name: '신청 마감' })).toBeDisabled();
    expect(screen.queryByRole('button', { name: '신청' })).not.toBeInTheDocument();
  });

  it('이미 신청한 회차는 상태 칩을 보여 준다', () => {
    login(true);
    items([
      { enrollmentId: 1, sessionId: 10, status: 'WAITING', waitingNumber: 2 },
      { enrollmentId: 2, sessionId: 99, status: 'CONFIRMED' },
    ]);
    setup();
    expect(screen.getByText('대기 2번')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: '신청' })).not.toBeInTheDocument();
  });

  it.each([
    ['CONFIRMED', '확정'],
    ['COMPLETED', '수료'],
  ])('%s 신청은 "%s" 칩이다', (status, label) => {
    login(true);
    items([{ enrollmentId: 1, sessionId: 10, status }]);
    setup();
    expect(screen.getByText(label)).toBeInTheDocument();
  });

  it('취소한 신청은 칩이 아니라 다시 신청할 수 있다', () => {
    login(true);
    items([{ enrollmentId: 1, sessionId: 10, status: 'CANCELLED' }]);
    setup();
    expect(screen.getByRole('button', { name: '신청' })).toBeEnabled();
  });

  it('내역을 불러오는 동안에는 신청 버튼이 비활성이다', () => {
    login(true);
    items([], true);
    setup();
    expect(screen.getByRole('button', { name: '신청' })).toBeDisabled();
  });

  it('신청하면 sessionId를 보내고 확정 메시지를 보여 준 뒤 내역을 다시 불러온다', async () => {
    login(true);
    enrollFn.mockResolvedValue({ id: 1, status: 'CONFIRMED' });
    setup();

    await userEvent.click(screen.getByRole('button', { name: '신청' }));

    expect(enrollFn).toHaveBeenCalledWith(10);
    expect(await screen.findByText('확정되었습니다.')).toBeInTheDocument();
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('대기로 등록되면 순번을 알려 준다', async () => {
    login(true);
    enrollFn.mockResolvedValue({ id: 1, status: 'WAITING', waitingNumber: 3 });
    setup();

    await userEvent.click(screen.getByRole('button', { name: '신청' }));

    expect(await screen.findByText('대기 3번으로 등록되었습니다.')).toBeInTheDocument();
  });

  it('실패하면 서버 message를 보여 주고 내역을 다시 불러온다', async () => {
    login(true);
    enrollFn.mockRejectedValue(new ApiError('이미 신청한 회차입니다.', 'ALREADY_ENROLLED'));
    vi.mocked(useEnroll).mockReturnValue({
      pending: false,
      error: new ApiError('이미 신청한 회차입니다.', 'ALREADY_ENROLLED'),
      enroll: enrollFn,
      reset: vi.fn(),
    });
    setup();

    await act(async () => {
      await userEvent.click(screen.getByRole('button', { name: '신청' }));
    });

    expect(screen.getByText('이미 신청한 회차입니다.')).toBeInTheDocument();
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('FORBIDDEN은 화면 문구로, UNAUTHORIZED는 보여 주지 않는다', () => {
    login(true);
    vi.mocked(useEnroll).mockReturnValue({
      pending: false,
      error: new ApiError('서버 문구', 'FORBIDDEN'),
      enroll: enrollFn,
      reset: vi.fn(),
    });
    const { unmount } = setup();
    expect(screen.getByText('권한이 없습니다.')).toBeInTheDocument();
    unmount();

    vi.mocked(useEnroll).mockReturnValue({
      pending: false,
      error: new ApiError('인증이 필요합니다.', 'UNAUTHORIZED'),
      enroll: enrollFn,
      reset: vi.fn(),
    });
    setup();
    expect(screen.queryByText('인증이 필요합니다.')).not.toBeInTheDocument();
  });

  it('신청 중(pending)에는 신청 버튼이 비활성이다', () => {
    login(true);
    vi.mocked(useEnroll).mockReturnValue({ pending: true, error: null, enroll: enrollFn, reset: vi.fn() });
    setup();
    expect(screen.getByRole('button', { name: '신청' })).toBeDisabled();
  });

  it('UNAUTHORIZED 오류는 알림으로 보여 주지 않는다', () => {
    login(true);
    vi.mocked(useEnroll).mockReturnValue({
      pending: false,
      error: new ApiError('인증이 필요합니다.', 'UNAUTHORIZED'),
      enroll: enrollFn,
      reset: vi.fn(),
    });
    setup();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('신청에 성공하면 내역 재조회가 비어 있어도 칩을 보여 주고 onEnrolled를 부른다', async () => {
    login(true);
    const onEnrolled = vi.fn();
    enrollFn.mockResolvedValue({ id: 1, status: 'WAITING', waitingNumber: 2 });
    render(
      <MemoryRouter>
        <EnrollmentStatusProvider onEnrolled={onEnrolled}>
          <EnrollButton sessionId={10} startDate={FUTURE} sessionStatus="OPEN" courseStatus="OPEN" />
        </EnrollmentStatusProvider>
      </MemoryRouter>,
    );

    await userEvent.click(screen.getByRole('button', { name: '신청' }));

    expect(await screen.findByText('대기 2번')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: '신청' })).not.toBeInTheDocument();
    expect(onEnrolled).toHaveBeenCalledTimes(1);
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('신청에 실패하면 칩을 만들지 않는다', async () => {
    login(true);
    enrollFn.mockRejectedValue(new ApiError('정원 초과', 'FULL'));
    setup();
    await userEvent.click(screen.getByRole('button', { name: '신청' }));
    expect(screen.getByRole('button', { name: '신청' })).toBeInTheDocument();
    expect(screen.queryByText('확정')).not.toBeInTheDocument();
  });

  describe('EnrollmentStatusProvider', () => {
    it('로그인 상태에서는 enabled: true로 내역을 한 번만 조회한다', () => {
      login(true);
      render(
        <MemoryRouter>
          <EnrollmentStatusProvider>
            <EnrollButton sessionId={10} startDate={FUTURE} sessionStatus="OPEN" courseStatus="OPEN" />
            <EnrollButton sessionId={11} startDate={FUTURE} sessionStatus="OPEN" courseStatus="OPEN" />
          </EnrollmentStatusProvider>
        </MemoryRouter>,
      );
      expect(vi.mocked(useMyEnrollments)).toHaveBeenCalledWith(undefined, { enabled: true });
      expect(vi.mocked(useMyEnrollments).mock.calls.every((c) => c[1]?.enabled === true)).toBe(true);
    });

    it('로그아웃하면 칩이 사라지고 로그인 링크가 나온다', () => {
      vi.mocked(useMyEnrollments).mockImplementation(
        (_status, options) =>
          ({
            data: options?.enabled ? [{ enrollmentId: 1, sessionId: 10, status: 'CONFIRMED' }] : [],
            loading: false,
            error: null,
            reload,
          }) as never,
      );
      const tree = () => (
        <MemoryRouter>
          <EnrollmentStatusProvider>
            <EnrollButton sessionId={10} startDate={FUTURE} sessionStatus="OPEN" courseStatus="OPEN" />
          </EnrollmentStatusProvider>
        </MemoryRouter>
      );
      login(true);
      const { rerender } = render(tree());
      expect(screen.getByText('확정')).toBeInTheDocument();

      login(false);
      rerender(tree());
      expect(screen.queryByText('확정')).not.toBeInTheDocument();
      expect(screen.getByRole('link', { name: '로그인 후 신청' })).toBeInTheDocument();
      expect(vi.mocked(useMyEnrollments)).toHaveBeenLastCalledWith(undefined, { enabled: false });
    });
  });
});
