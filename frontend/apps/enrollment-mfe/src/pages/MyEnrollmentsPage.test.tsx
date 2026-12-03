import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../shared/apiError';
import { todayString } from '../shared/date';
import { useCancelEnrollment } from './hooks/useCancelEnrollment';
import { useMyEnrollments } from './hooks/useMyEnrollments';
import MyEnrollmentsPage from './MyEnrollmentsPage';

vi.mock('./hooks/useCancelEnrollment', () => ({ useCancelEnrollment: vi.fn() }));
vi.mock('./hooks/useMyEnrollments', () => ({ useMyEnrollments: vi.fn() }));

const reload = vi.fn();
const cancelFn = vi.fn();
const listMock = vi.mocked(useMyEnrollments);

const FUTURE = '2099-01-01';

const base = { sessionPlace: 'A동', sessionStatus: 'OPEN', sessionStartDate: FUTURE };
const rows = [
  { ...base, enrollmentId: 1, courseId: 7, courseTitle: 'JPA 기초', status: 'CONFIRMED' },
  { ...base, enrollmentId: 2, courseId: 8, courseTitle: 'Spring 심화', status: 'WAITING', waitingNumber: 2 },
  { ...base, enrollmentId: 3, courseId: 9, courseTitle: '취소된 과정', status: 'CANCELLED' },
  { ...base, enrollmentId: 4, courseId: 10, courseTitle: '수료한 과정', status: 'COMPLETED' },
  {
    ...base,
    enrollmentId: 5,
    courseId: 11,
    courseTitle: '지난 과정',
    status: 'CONFIRMED',
    sessionStartDate: '2000-01-01',
  },
  {
    ...base,
    enrollmentId: 6,
    courseId: 12,
    courseTitle: '당일 과정',
    status: 'CONFIRMED',
    sessionStartDate: todayString(),
  },
  {
    ...base,
    enrollmentId: 7,
    courseId: 13,
    courseTitle: '종료 회차',
    status: 'WAITING',
    waitingNumber: 1,
    sessionStatus: 'CLOSED',
  },
];

function LocationProbe() {
  const loc = useLocation();
  return <div data-testid="loc">{loc.pathname + loc.search}</div>;
}

// 내역 한 줄(li)은 이름이 없어서, 과정 링크 이름으로 찾는다.
function itemOf(title: RegExp) {
  return screen.getAllByRole('listitem').find((li) => within(li).queryByRole('link', { name: title }))!;
}

function setup(url = '/my/enrollments') {
  return render(
    <MemoryRouter initialEntries={[url]}>
      <LocationProbe />
      <MyEnrollmentsPage />
    </MemoryRouter>,
  );
}

function returns(over: Partial<ReturnType<typeof useMyEnrollments>>) {
  listMock.mockReturnValue({ data: [], loading: false, error: null, reload, ...over } as never);
}

describe('MyEnrollmentsPage', () => {
  beforeEach(() => {
    reload.mockReset();
    cancelFn.mockReset();
    listMock.mockReset();
    vi.mocked(useCancelEnrollment).mockReturnValue({ pending: false, error: null, cancel: cancelFn, reset: vi.fn() });
    returns({ data: rows as never });
  });

  it('과정 제목은 상세 링크이고 대기는 순번을 보여 준다', () => {
    setup();
    expect(screen.getByRole('link', { name: 'JPA 기초' })).toHaveAttribute('href', '/courses/7');
    const waitingRow = itemOf(/Spring 심화/);
    expect(within(waitingRow).getByText('대기 2번')).toBeInTheDocument();
  });

  it('취소 버튼은 확정·대기이고 회차가 열려 있으며 시작일이 오늘 이후일 때만 보인다', () => {
    setup();
    const hasCancel = (title: RegExp) => within(itemOf(title)).queryByRole('button', { name: '취소' }) !== null;

    expect(hasCancel(/JPA 기초/)).toBe(true);
    expect(hasCancel(/Spring 심화/)).toBe(true);
    expect(hasCancel(/취소된 과정/)).toBe(false);
    expect(hasCancel(/수료한 과정/)).toBe(false);
    expect(hasCancel(/지난 과정/)).toBe(false);
    expect(hasCancel(/당일 과정/)).toBe(false);
    expect(hasCancel(/종료 회차/)).toBe(false);
  });

  it('필터를 고르면 status로 조회하고 URL 쿼리에 남긴다', async () => {
    setup();
    expect(listMock).toHaveBeenLastCalledWith(undefined);

    await userEvent.click(screen.getByRole('button', { name: '대기' }));
    expect(listMock).toHaveBeenLastCalledWith('WAITING');
    expect(screen.getByTestId('loc')).toHaveTextContent('/my/enrollments?status=WAITING');

    await userEvent.click(screen.getByRole('button', { name: '전체' }));
    expect(listMock).toHaveBeenLastCalledWith(undefined);
    expect(screen.getByTestId('loc')).toHaveTextContent(/^\/my\/enrollments$/);
  });

  it('URL의 status로 시작한다. 알 수 없는 값은 전체다', () => {
    setup('/my/enrollments?status=COMPLETED');
    expect(listMock).toHaveBeenLastCalledWith('COMPLETED');
  });

  it('알 수 없는 status는 전체로 본다', () => {
    setup('/my/enrollments?status=XXX');
    expect(listMock).toHaveBeenLastCalledWith(undefined);
  });

  it('취소 확인 창에서 확정하면 취소하고 성공 메시지와 함께 다시 불러온다', async () => {
    cancelFn.mockResolvedValue({ id: 1, status: 'CANCELLED' });
    setup();

    await userEvent.click(within(itemOf(/JPA 기초/)).getByRole('button', { name: '취소' }));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByText(/확정자가 취소하면 대기 1순위가 자동 확정됩니다/)).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: '신청 취소' }));

    expect(cancelFn).toHaveBeenCalledWith(1);
    expect(await screen.findByText('신청을 취소했습니다.')).toBeInTheDocument();
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('취소가 실패하면 서버 message를 보여 주고 다시 불러온다', async () => {
    cancelFn.mockRejectedValue(new ApiError('이미 취소된 신청입니다.', 'ALREADY_CANCELLED'));
    setup();

    await userEvent.click(within(itemOf(/JPA 기초/)).getByRole('button', { name: '취소' }));
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '신청 취소' }));

    expect(await screen.findByText('이미 취소된 신청입니다.')).toBeInTheDocument();
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('확인 창에서 닫으면 취소하지 않는다', async () => {
    setup();
    await userEvent.click(within(itemOf(/JPA 기초/)).getByRole('button', { name: '취소' }));
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '취소' }));
    expect(cancelFn).not.toHaveBeenCalled();
  });

  it('불러오는 동안에는 "내역 없음"을 보여 주지 않는다', () => {
    returns({ data: [], loading: true });
    setup();
    expect(screen.getByLabelText('불러오는 중')).toBeInTheDocument();
    expect(screen.queryByText('신청 내역이 없습니다.')).not.toBeInTheDocument();
  });

  it('내역이 없으면 안내한다', () => {
    returns({ data: [] });
    setup();
    expect(screen.getByText('신청 내역이 없습니다.')).toBeInTheDocument();
  });

  it('조회가 실패하면 오류를 보여 준다', () => {
    returns({ data: [], error: new ApiError('서버 오류') });
    setup();
    expect(screen.getByText(/신청 내역을 불러오지 못했습니다\. \(서버 오류\)/)).toBeInTheDocument();
  });

  it('취소가 UNAUTHORIZED로 실패하면 알림을 띄우지 않고 다시 불러온다', async () => {
    cancelFn.mockRejectedValue(new ApiError('인증이 필요합니다.', 'UNAUTHORIZED'));
    setup();

    await userEvent.click(within(itemOf(/JPA 기초/)).getByRole('button', { name: '취소' }));
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '신청 취소' }));

    expect(cancelFn).toHaveBeenCalledWith(1);
    expect(reload).toHaveBeenCalledTimes(1);
    expect(screen.queryByText('인증이 필요합니다.')).not.toBeInTheDocument();
  });
});
