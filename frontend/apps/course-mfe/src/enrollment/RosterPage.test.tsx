import type { RosterResponse } from '@eduhub/api-client';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../shared/apiError';
import { todayString } from '../shared/date';
import { useCompleteSession } from './hooks/useCompleteSession';
import { useRoster } from './hooks/useRoster';
import RosterPage from './RosterPage';

vi.mock('./hooks/useRoster', () => ({ useRoster: vi.fn() }));
vi.mock('./hooks/useCompleteSession', () => ({ useCompleteSession: vi.fn() }));

const rosterMock = vi.mocked(useRoster);
const reload = vi.fn();
const completeFn = vi.fn();

const roster: RosterResponse = {
  sessionId: 10,
  courseTitle: 'JPA 기초',
  startDate: '2000-01-01',
  place: 'A동',
  capacity: 5,
  confirmedCount: 3,
  status: 'OPEN',
  confirmed: [
    { enrollmentId: 1, employeeId: 101, employeeNo: 'E1001', name: '김사원', status: 'CONFIRMED' },
    { enrollmentId: 2, employeeId: 102, employeeNo: 'E1002', name: '이사원', status: 'CONFIRMED' },
    { enrollmentId: 3, employeeId: 103, employeeNo: 'E1003', name: '박수료', status: 'COMPLETED' },
    { enrollmentId: 4, employeeId: 104, employeeNo: null, name: null, status: 'CONFIRMED' },
  ],
  waiting: [
    { enrollmentId: 5, employeeId: 105, employeeNo: 'E1005', name: '최대기', status: 'WAITING', waitingNumber: 1 },
  ],
};

function mockRoster(data: RosterResponse | null, extra: Partial<ReturnType<typeof useRoster>> = {}) {
  rosterMock.mockReturnValue({ data, loading: false, error: null, reload, ...extra });
}

function mockComplete(pending = false) {
  vi.mocked(useCompleteSession).mockReturnValue({ pending, error: null, complete: completeFn, reset: vi.fn() });
}

function Wrapped({ path = '/admin/sessions/10/roster' }: { path?: string }) {
  return (
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/admin/sessions/:sessionId/roster" element={<RosterPage />} />
      </Routes>
    </MemoryRouter>
  );
}

function setup(path = '/admin/sessions/10/roster') {
  return render(<Wrapped path={path} />);
}

describe('RosterPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockRoster(roster);
    mockComplete();
  });

  it('URL의 sessionId로 조회하고 머리·두 표·과정 관리 링크를 보여 준다', () => {
    setup();

    expect(rosterMock).toHaveBeenCalledWith(10);
    expect(screen.getByRole('heading', { name: 'JPA 기초' })).toBeInTheDocument();
    expect(screen.getByRole('img', { name: '2000년 1월 1일 토요일' })).toBeInTheDocument();
    expect(screen.getByText('A동')).toBeInTheDocument();
    expect(screen.getByText('5명')).toBeInTheDocument();
    expect(screen.getByText('3명')).toBeInTheDocument();
    expect(screen.getByText('1명')).toBeInTheDocument();
    expect(screen.getByText('모집 중')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: '과정 관리로' })).toHaveAttribute('href', '/admin');

    const confirmedTable = screen.getByRole('table', { name: '확정·수료 명단' });
    expect(within(confirmedTable).getByText('김사원')).toBeInTheDocument();
    expect(within(confirmedTable).getByText('수료')).toBeInTheDocument();
    const waitingTable = screen.getByRole('table', { name: '대기 명단' });
    expect(within(waitingTable).getByText('최대기')).toBeInTheDocument();
    expect(within(waitingTable).getByText('1')).toBeInTheDocument();
  });

  it('이름이 null이면 "이름 없음 (사원 ID n)"으로 보여 준다', () => {
    setup();
    expect(screen.getByText('이름 없음 (사원 ID 104)')).toBeInTheDocument();
  });

  it('확정자만 체크할 수 있고 수료자는 체크 불가다', () => {
    setup();
    expect(screen.getByRole('checkbox', { name: '김사원 선택' })).toBeEnabled();
    expect(screen.getByRole('checkbox', { name: '박수료 선택' })).toBeDisabled();
  });

  it('전체 선택은 확정자만 고른다', async () => {
    const user = userEvent.setup();
    setup();
    await user.click(screen.getByRole('checkbox', { name: '확정자 전체 선택' }));

    expect(screen.getByRole('checkbox', { name: '김사원 선택' })).toBeChecked();
    expect(screen.getByRole('checkbox', { name: '박수료 선택' })).not.toBeChecked();
    expect(screen.getByRole('button', { name: '선택한 3명 수료 처리' })).toBeEnabled();

    await user.click(screen.getByRole('checkbox', { name: '확정자 전체 선택' }));
    expect(screen.getByRole('button', { name: '선택한 0명 수료 처리' })).toBeDisabled();
  });

  it('선택한 직원으로 수료 처리하고 "N명을 수료 처리했습니다."를 보인 뒤 선택을 해제하고 다시 불러온다', async () => {
    const user = userEvent.setup();
    completeFn.mockResolvedValue({ completed: [101], failed: [] });
    setup();

    await user.click(screen.getByRole('checkbox', { name: '김사원 선택' }));
    await user.click(screen.getByRole('button', { name: '선택한 1명 수료 처리' }));

    expect(completeFn).toHaveBeenCalledWith(10, [101]);
    expect(await screen.findByText('1명을 수료 처리했습니다.')).toBeInTheDocument();
    expect(reload).toHaveBeenCalledTimes(1);
    expect(screen.getByRole('checkbox', { name: '김사원 선택' })).not.toBeChecked();
  });

  it('실패 목록을 이름과 한국어 사유로 보여 주고, 모르는 사유는 원문을 쓴다', async () => {
    const user = userEvent.setup();
    completeFn.mockResolvedValue({
      completed: [101],
      failed: [
        { employeeId: 102, reason: 'NOT_ENROLLED' },
        { employeeId: 105, reason: 'WAITING' },
        { employeeId: 103, reason: 'ALREADY_COMPLETED' },
        { employeeId: 104, reason: 'MYSTERY' },
        { employeeId: 999 },
      ],
    });
    setup();

    await user.click(screen.getByRole('checkbox', { name: '김사원 선택' }));
    await user.click(screen.getByRole('button', { name: '선택한 1명 수료 처리' }));

    const list = await screen.findByRole('list', { name: '수료 실패 목록' });
    const items = within(list)
      .getAllByRole('listitem')
      .map((li) => li.textContent);
    expect(items).toEqual([
      '이사원 (E1002): 유효한 신청 없음',
      '최대기 (E1005): 대기 중',
      '박수료 (E1003): 이미 수료',
      '사원 ID 104: MYSTERY',
      '사원 ID 999: 사유 없음',
    ]);
    expect(screen.getByText(/1명을 수료 처리했습니다\./)).toBeInTheDocument();
  });

  it('요청 전체가 실패하면(409) 서버 message를 보여 주고 다시 불러온다', async () => {
    const user = userEvent.setup();
    completeFn.mockRejectedValue(new ApiError('이미 종료된 회차입니다.', 'CONFLICT'));
    setup();

    await user.click(screen.getByRole('checkbox', { name: '김사원 선택' }));
    await user.click(screen.getByRole('button', { name: '선택한 1명 수료 처리' }));

    expect(await screen.findByText('이미 종료된 회차입니다.')).toBeInTheDocument();
    expect(reload).toHaveBeenCalledTimes(1);
    expect(screen.getByRole('checkbox', { name: '김사원 선택' })).not.toBeChecked();
  });

  it('403이면 화면 문구를 보여 준다', async () => {
    const user = userEvent.setup();
    completeFn.mockRejectedValue(new ApiError('Access Denied', 'FORBIDDEN'));
    setup();

    await user.click(screen.getByRole('checkbox', { name: '김사원 선택' }));
    await user.click(screen.getByRole('button', { name: '선택한 1명 수료 처리' }));

    expect(await screen.findByText('권한이 없습니다.')).toBeInTheDocument();
  });

  it('시작 전 회차(D-36)는 버튼이 활성이고, 누르면 확인 창을 띄우며 확인해야 요청한다', async () => {
    const user = userEvent.setup();
    completeFn.mockResolvedValue({ completed: [101], failed: [] });
    mockRoster({ ...roster, startDate: '2099-01-01' });
    setup();

    await user.click(screen.getByRole('checkbox', { name: '김사원 선택' }));
    expect(screen.getByRole('button', { name: '선택한 1명 수료 처리' })).toBeEnabled();
    await user.click(screen.getByRole('button', { name: '선택한 1명 수료 처리' }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('아직 시작하지 않은 회차입니다. 1명을 수료 처리할까요?')).toBeInTheDocument();
    expect(completeFn).not.toHaveBeenCalled();

    await user.click(within(dialog).getByRole('button', { name: '수료 처리' }));
    expect(completeFn).toHaveBeenCalledWith(10, [101]);
    expect(await screen.findByText('1명을 수료 처리했습니다.')).toBeInTheDocument();
  });

  it('시작 전 회차의 확인 창에서 취소하면 요청하지 않는다', async () => {
    const user = userEvent.setup();
    mockRoster({ ...roster, startDate: '2099-01-01' });
    setup();

    await user.click(screen.getByRole('checkbox', { name: '김사원 선택' }));
    await user.click(screen.getByRole('button', { name: '선택한 1명 수료 처리' }));
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: '취소' }));

    expect(completeFn).not.toHaveBeenCalled();
  });

  it('시작일이 오늘이면 확인 창 없이 바로 수료 처리한다', async () => {
    const user = userEvent.setup();
    completeFn.mockResolvedValue({ completed: [101], failed: [] });
    mockRoster({ ...roster, startDate: todayString() });
    setup();

    await user.click(screen.getByRole('checkbox', { name: '김사원 선택' }));
    await user.click(screen.getByRole('button', { name: '선택한 1명 수료 처리' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(completeFn).toHaveBeenCalledWith(10, [101]);
  });

  it('처리 중에는 선택해 둔 수료 버튼도 막는다', async () => {
    const user = userEvent.setup();
    const view = setup();
    await user.click(screen.getByRole('checkbox', { name: '김사원 선택' }));
    expect(screen.getByRole('button', { name: '선택한 1명 수료 처리' })).toBeEnabled();

    mockComplete(true);
    view.rerender(<Wrapped />);
    expect(screen.getByRole('button', { name: '선택한 1명 수료 처리' })).toBeDisabled();
  });

  it('다시 불러오는 중에는 선택해 둔 수료 버튼도 막는다', async () => {
    const user = userEvent.setup();
    const view = setup();
    await user.click(screen.getByRole('checkbox', { name: '김사원 선택' }));
    expect(screen.getByRole('button', { name: '선택한 1명 수료 처리' })).toBeEnabled();

    mockRoster(roster, { loading: true });
    view.rerender(<Wrapped />);
    expect(screen.getByRole('button', { name: '선택한 1명 수료 처리' })).toBeDisabled();
  });

  it('종료(CLOSED) 회차도 확정자를 수료 처리할 수 있다(D-28)', async () => {
    const user = userEvent.setup();
    mockRoster({ ...roster, status: 'CLOSED' });
    setup();

    await user.click(screen.getByRole('checkbox', { name: '김사원 선택' }));
    expect(screen.getByRole('button', { name: '선택한 1명 수료 처리' })).toBeEnabled();
  });

  it('처리 중에는 체크박스와 전체 선택도 막는다', () => {
    mockComplete(true);
    setup();

    expect(screen.getByRole('checkbox', { name: '확정자 전체 선택' })).toBeDisabled();
    expect(screen.getByRole('checkbox', { name: '김사원 선택' })).toBeDisabled();
  });

  it('다시 불러오는 중에는 표를 유지하되 체크박스·버튼을 막고 작은 스피너를 보인다', () => {
    mockRoster(roster, { loading: true });
    setup();

    expect(screen.getByRole('table', { name: '확정·수료 명단' })).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: '다시 불러오는 중' })).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: '김사원 선택' })).toBeDisabled();
    expect(screen.getByRole('checkbox', { name: '확정자 전체 선택' })).toBeDisabled();
    expect(screen.getByRole('button', { name: '선택한 0명 수료 처리' })).toBeDisabled();
  });

  it('제출 직전에 명단에 없는 직원은 걸러 낸다', async () => {
    const user = userEvent.setup();
    completeFn.mockResolvedValue({ completed: [102], failed: [] });
    const view = setup();

    await user.click(screen.getByRole('checkbox', { name: '김사원 선택' }));
    await user.click(screen.getByRole('checkbox', { name: '이사원 선택' }));
    // 김사원이 명단에서 사라진 새 명단으로 바뀐다(선택 상태는 그대로).
    mockRoster({ ...roster, confirmed: roster.confirmed!.filter((e) => e.employeeId !== 101) });
    view.rerender(<Wrapped />);
    await user.click(screen.getByRole('button', { name: '선택한 1명 수료 처리' }));

    expect(completeFn).toHaveBeenCalledWith(10, [102]);
  });

  it('로딩 중에는 표를 그리지 않는다', () => {
    mockRoster(null, { loading: true });
    setup();
    expect(screen.getByRole('progressbar', { name: '불러오는 중' })).toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('조회 오류는 Alert로 보여 준다(403은 화면 문구)', () => {
    mockRoster(null, { error: new ApiError('Access Denied', 'FORBIDDEN') });
    setup();
    expect(screen.getByRole('alert')).toHaveTextContent('명단을 불러오지 못했습니다. (권한이 없습니다.)');
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('404는 "회차를 찾을 수 없습니다."를 보여 준다', () => {
    mockRoster(null, { error: new ApiError('회차를 찾을 수 없습니다: 99', 'NOT_FOUND') });
    setup();
    expect(screen.getByRole('alert')).toHaveTextContent('회차를 찾을 수 없습니다.');
  });

  it.each(['abc', '0', '-1', '1.5'])('sessionId가 %s 이면 조회하지 않고 404 안내를 보여 준다', (value) => {
    setup(`/admin/sessions/${value}/roster`);
    expect(screen.getByRole('alert')).toHaveTextContent('회차를 찾을 수 없습니다.');
    expect(rosterMock).not.toHaveBeenCalled();
  });
});
