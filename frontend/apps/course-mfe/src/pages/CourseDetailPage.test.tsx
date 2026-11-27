import type { CourseDetailResponse } from '@eduhub/api-client';
import { useState } from 'react';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useCourseDetail } from '../hooks/useCourseDetail';
import CourseDetailPage from './CourseDetailPage';

vi.mock('../hooks/useCourseDetail', () => ({
  useCourseDetail: vi.fn(),
}));

const useCourseDetailMock = vi.mocked(useCourseDetail);

describe('CourseDetailPage', () => {
  beforeEach(() => {
    useCourseDetailMock.mockReset();
  });

  it('과정 정보와 회차 표를 보여준다', () => {
    useCourseDetailMock.mockReturnValue({
      data: {
        id: 1,
        title: 'JPA 기초',
        category: '개발',
        description: 'JPA 입문 과정',
        status: 'OPEN',
        sessions: [
          { id: 10, startDate: '2026-12-01', place: '본사 3층', capacity: 20, remainingSeats: 15, status: 'OPEN' },
          { id: 11, startDate: '2026-12-15', place: '온라인', capacity: 30, remainingSeats: 30, status: 'CLOSED' },
        ],
      },
      loading: false,
      error: null,
      notFound: false,
    });

    render(<CourseDetailPage courseId={1} onBack={vi.fn()} />);

    expect(screen.getByRole('heading', { name: /^JPA 기초/ })).toBeInTheDocument();
    expect(screen.getByText('JPA 입문 과정')).toBeInTheDocument();
    expect(useCourseDetailMock).toHaveBeenCalledWith(1, 0);

    const rows = screen.getAllByRole('row');
    // 머리글 1행 + 회차 2행
    expect(rows).toHaveLength(3);
    const first = within(rows[1]);
    expect(first.getByRole('cell', { name: '2026.12.01 (화)' })).toBeInTheDocument();
    expect(first.getByRole('cell', { name: '본사 3층' })).toBeInTheDocument();
    expect(first.getByRole('cell', { name: '20' })).toBeInTheDocument();
    expect(first.getByRole('cell', { name: '15' })).toBeInTheDocument();
    expect(first.getByText('운영중')).toBeInTheDocument();
    expect(within(rows[2]).getByText('종료')).toBeInTheDocument();
  });

  it('회차가 없으면 안내 문구를 보여준다', () => {
    useCourseDetailMock.mockReturnValue({
      data: { id: 1, title: 'JPA 기초', category: '개발', status: 'OPEN', sessions: [] },
      loading: false,
      error: null,
      notFound: false,
    });

    render(<CourseDetailPage courseId={1} onBack={vi.fn()} />);

    expect(screen.getByText('등록된 회차가 없습니다.')).toBeInTheDocument();
  });

  it('과정이 없으면 404 안내를 보여준다', () => {
    useCourseDetailMock.mockReturnValue({
      data: null,
      loading: false,
      error: new Error('Request failed with status code 404'),
      notFound: true,
    });

    render(<CourseDetailPage courseId={999} onBack={vi.fn()} />);

    expect(screen.getByRole('alert')).toHaveTextContent('과정을 찾을 수 없습니다.');
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('불러오지 못하면 에러 메시지를 보여준다', () => {
    useCourseDetailMock.mockReturnValue({
      data: null,
      loading: false,
      error: new Error('Network Error'),
      notFound: false,
    });

    render(<CourseDetailPage courseId={1} onBack={vi.fn()} />);

    expect(screen.getByRole('alert')).toHaveTextContent('과정 정보를 불러오지 못했습니다. (Network Error)');
  });

  it('불러오는 중에는 로딩 표시를 보여준다', () => {
    useCourseDetailMock.mockReturnValue({ data: null, loading: true, error: null, notFound: false });

    render(<CourseDetailPage courseId={1} onBack={vi.fn()} />);

    expect(screen.getByRole('progressbar')).toBeInTheDocument();
  });

  it('목록으로 버튼을 누르면 onBack을 부른다', async () => {
    useCourseDetailMock.mockReturnValue({ data: null, loading: true, error: null, notFound: false });
    const onBack = vi.fn();

    render(<CourseDetailPage courseId={1} onBack={onBack} />);
    await userEvent.click(screen.getByRole('button', { name: /과정 목록으로/ }));

    expect(onBack).toHaveBeenCalled();
  });

  it('renderSessionAction이 있으면 회차 행마다 신청 열을 그리고 회차·과정을 넘긴다', () => {
    useCourseDetailMock.mockReturnValue({
      data: {
        id: 1,
        title: 'JPA 기초',
        category: '개발',
        status: 'OPEN',
        sessions: [
          { id: 10, startDate: '2026-12-01', place: 'A', capacity: 20, remainingSeats: 15, status: 'OPEN' },
          { id: 11, startDate: '2026-12-15', place: 'B', capacity: 30, remainingSeats: 30, status: 'OPEN' },
        ],
      },
      loading: false,
      error: null,
      notFound: false,
    });
    const renderSessionAction = vi.fn((session) => <button>신청-{session.id}</button>);

    render(<CourseDetailPage courseId={1} onBack={vi.fn()} renderSessionAction={renderSessionAction} />);

    expect(screen.getByRole('columnheader', { name: '신청' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '신청-10' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '신청-11' })).toBeInTheDocument();
    expect(renderSessionAction).toHaveBeenCalledWith(
      expect.objectContaining({ id: 10 }),
      expect.objectContaining({ id: 1 }),
    );
  });

  it('renderSessionAction이 없으면 신청 열이 없다', () => {
    useCourseDetailMock.mockReturnValue({
      data: { id: 1, title: 'JPA 기초', category: '개발', status: 'OPEN', sessions: [] },
      loading: false,
      error: null,
      notFound: false,
    });

    render(<CourseDetailPage courseId={1} onBack={vi.fn()} />);

    expect(screen.queryByRole('columnheader', { name: '신청' })).not.toBeInTheDocument();
  });

  it('reloadKey를 상세 훅에 넘긴다', () => {
    useCourseDetailMock.mockReturnValue({ data: null, loading: true, error: null, notFound: false });
    const { rerender } = render(<CourseDetailPage courseId={1} onBack={vi.fn()} reloadKey={0} />);
    rerender(<CourseDetailPage courseId={1} onBack={vi.fn()} reloadKey={3} />);
    expect(useCourseDetailMock).toHaveBeenLastCalledWith(1, 3);
  });

  it('다시 불러오는 중에도 회차 행이 그대로 유지된다(행 안 상태가 사라지지 않는다)', async () => {
    const detail: CourseDetailResponse = {
      id: 1,
      title: 'JPA 기초',
      category: '개발',
      status: 'OPEN',
      sessions: [{ id: 10, startDate: '2026-12-01', place: 'A', capacity: 20, remainingSeats: 15, status: 'OPEN' }],
    };
    useCourseDetailMock.mockReturnValue({ data: detail, loading: false, error: null, notFound: false });
    function Counter() {
      const [n, setN] = useState(0);
      return <button onClick={() => setN(n + 1)}>클릭-{n}</button>;
    }
    const slot = () => <Counter />;
    const { rerender } = render(
      <CourseDetailPage courseId={1} onBack={vi.fn()} renderSessionAction={slot} reloadKey={0} />,
    );
    await userEvent.click(screen.getByRole('button', { name: '클릭-0' }));

    useCourseDetailMock.mockReturnValue({
      data: { ...detail, sessions: [{ ...detail.sessions![0], remainingSeats: 14 }] },
      loading: false,
      error: null,
      notFound: false,
    });
    rerender(<CourseDetailPage courseId={1} onBack={vi.fn()} renderSessionAction={slot} reloadKey={1} />);

    expect(screen.getByRole('button', { name: '클릭-1' })).toBeInTheDocument();
    expect(screen.getByRole('cell', { name: '14' })).toBeInTheDocument();
  });
});
