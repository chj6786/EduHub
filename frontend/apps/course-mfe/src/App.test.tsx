import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from './App';
import { authApi } from './api/authApi';
import { tokenStore } from './api/tokenStore';
import { AuthProvider } from './auth/AuthContext';
import { useEnroll } from './enrollment/hooks/useEnroll';
import { useMyEnrollments } from './enrollment/hooks/useMyEnrollments';
import { useCourseDetail } from './hooks/useCourseDetail';
import { useCourses } from './hooks/useCourses';

vi.mock('./api/authApi', () => ({ authApi: { login: vi.fn(), me: vi.fn() } }));
vi.mock('./hooks/useCourses', () => ({ useCourses: vi.fn() }));
vi.mock('./enrollment/hooks/useEnroll', () => ({ useEnroll: vi.fn() }));
vi.mock('./enrollment/hooks/useMyEnrollments', () => ({ useMyEnrollments: vi.fn() }));
vi.mock('./hooks/useCourseDetail', () => ({ useCourseDetail: vi.fn() }));
// 관리자 화면 안의 데이터 조회는 이 테스트의 관심사가 아니다.
vi.mock('./enrollment/RosterPage', () => ({ default: () => <div>명단 화면</div> }));
vi.mock('./pages/admin/AdminCoursePage', () => ({ default: () => <div>관리자 화면</div> }));

function LocationProbe() {
  const loc = useLocation();
  return <div data-testid="loc">{loc.pathname + loc.search}</div>;
}

function setup(url: string | string[]) {
  return render(
    <MemoryRouter
      initialEntries={Array.isArray(url) ? url : [url]}
      initialIndex={Array.isArray(url) ? url.length - 1 : 0}
    >
      <LocationProbe />
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

function loginAs(role: string, name: string) {
  const user = { id: 1, employeeNo: 'X', name, role };
  tokenStore.save({ accessToken: 't', expiresIn: 3600, user });
  vi.mocked(authApi.me).mockResolvedValue({ data: user } as never);
}

describe('App', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.mocked(authApi.me).mockReset();
    vi.mocked(useCourses).mockReturnValue({
      data: {
        content: [{ id: 7, title: 'JPA 기초', category: '개발', status: 'OPEN' }],
        page: 0,
        size: 20,
        totalElements: 1,
      },
      loading: false,
      error: null,
    });
    vi.mocked(useEnroll).mockReturnValue({ pending: false, error: null, enroll: vi.fn(), reset: vi.fn() });
    vi.mocked(useMyEnrollments).mockReturnValue({ data: [], loading: false, error: null, reload: vi.fn() });
    vi.mocked(useCourseDetail).mockReturnValue({
      data: {
        id: 7,
        title: 'JPA 상세',
        category: '개발',
        status: 'OPEN',
        sessions: [{ id: 10, startDate: '2099-01-01', place: 'A동', capacity: 5, remainingSeats: 5, status: 'OPEN' }],
      },
      loading: false,
      error: null,
      notFound: false,
    });
  });

  it('/ 는 과정 목록으로 간다', () => {
    setup('/');
    expect(screen.getByRole('heading', { name: '교육과정' })).toBeInTheDocument();
  });

  it('목록에서 상세로 갔다가 뒤로 돌아온다', async () => {
    const user = userEvent.setup();
    setup('/courses');

    await user.click(screen.getByRole('cell', { name: 'JPA 기초' }));
    expect(screen.getByRole('heading', { name: /^JPA 상세/ })).toBeInTheDocument();
    expect(useCourseDetail).toHaveBeenCalledWith(7, 0);

    await user.click(screen.getByRole('button', { name: /과정 목록으로/ }));
    expect(screen.getByRole('heading', { name: '교육과정' })).toBeInTheDocument();
  });

  it('없는 경로는 404 안내를 보여 준다', () => {
    setup('/nowhere');
    expect(screen.getByRole('heading', { name: '페이지를 찾을 수 없습니다' })).toBeInTheDocument();
  });

  it('비로그인으로 /admin에 가면 로그인 화면으로 간다', () => {
    setup('/admin');
    expect(screen.queryByText('관리자 화면')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: '로그인' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: '과정 관리' })).not.toBeInTheDocument();
  });

  it('사원이 /admin에 가면 안내를 본다', async () => {
    loginAs('EMPLOYEE', '홍길동');
    setup('/admin');
    expect(await screen.findByText('관리자만 사용할 수 있는 화면입니다.')).toBeInTheDocument();
    expect(screen.getByText('홍길동')).toBeInTheDocument(); // 로그아웃되지 않았다
    expect(screen.queryByText('관리자 화면')).not.toBeInTheDocument();
  });

  it.each(['/courses/abc', '/courses/0', '/courses/-1'])('%s 는 404를 보여 준다', (path) => {
    setup(path);
    expect(screen.getByRole('heading', { name: '페이지를 찾을 수 없습니다' })).toBeInTheDocument();
  });

  it('상세에 직접 들어오면 뒤로 가기는 /courses로 간다', async () => {
    const user = userEvent.setup();
    setup('/courses/7');
    await user.click(screen.getByRole('button', { name: /과정 목록으로/ }));
    expect(screen.getByTestId('loc')).toHaveTextContent(/^\/courses$/);
  });

  it('목록을 거쳐 들어오면 뒤로 가기는 쿼리가 있는 이전 목록으로 간다', async () => {
    const user = userEvent.setup();
    setup('/courses?keyword=JPA&page=2');
    await user.click(screen.getByRole('cell', { name: 'JPA 기초' }));
    expect(screen.getByTestId('loc')).toHaveTextContent('/courses/7');
    await user.click(screen.getByRole('button', { name: /과정 목록으로/ }));
    expect(screen.getByTestId('loc')).toHaveTextContent('/courses?keyword=JPA&page=2');
  });

  it('상세 화면의 회차 행에 신청 슬롯이 연결된다(비로그인은 로그인 링크)', () => {
    setup('/courses/7');
    expect(screen.getByRole('link', { name: '로그인 후 신청' })).toHaveAttribute('href', '/login');
  });

  it('/my/enrollments: 비로그인이면 /login으로 간다', () => {
    setup('/my/enrollments');
    expect(screen.getByTestId('loc')).toHaveTextContent('/login');
  });

  it('/my/enrollments: 로그인하면 내 신청 내역 화면을 보인다', async () => {
    loginAs('EMPLOYEE', '홍길동');
    setup('/my/enrollments');
    expect(await screen.findByRole('heading', { name: '내 신청 내역' })).toBeInTheDocument();
    expect(screen.getByText('신청 내역이 없습니다.')).toBeInTheDocument();
  });

  it('관리자가 /admin에 가면 관리 화면이 보인다', async () => {
    loginAs('ADMIN', '관리자');
    setup('/admin');
    expect(await screen.findByText('관리자 화면')).toBeInTheDocument();
  });

  it('/admin/sessions/:id/roster: 관리자는 명단 화면을 본다', async () => {
    loginAs('ADMIN', '관리자');
    setup('/admin/sessions/10/roster');
    expect(await screen.findByText('명단 화면')).toBeInTheDocument();
  });

  it('/admin/sessions/:id/roster: 사원은 관리자 안내를 본다', async () => {
    loginAs('EMPLOYEE', '홍길동');
    setup('/admin/sessions/10/roster');
    expect(await screen.findByText('관리자만 사용할 수 있는 화면입니다.')).toBeInTheDocument();
    expect(screen.getByText('홍길동')).toBeInTheDocument(); // 로그아웃되지 않았다
    expect(screen.queryByText('명단 화면')).not.toBeInTheDocument();
  });

  it('/admin/sessions/:id/roster: 비로그인은 /login으로 간다', () => {
    setup('/admin/sessions/10/roster');
    expect(screen.getByTestId('loc')).toHaveTextContent('/login');
    expect(screen.queryByText('명단 화면')).not.toBeInTheDocument();
  });

  it('/admin에서 로그아웃하면 /courses에 남는다', async () => {
    const user = userEvent.setup();
    loginAs('ADMIN', '관리자');
    setup('/admin');
    await screen.findByText('관리자 화면');
    await user.click(screen.getByRole('button', { name: '로그아웃' }));
    expect(screen.getByTestId('loc')).toHaveTextContent(/^\/courses$/);
  });

  it('목록에서 로그아웃해도 /courses다', async () => {
    const user = userEvent.setup();
    loginAs('EMPLOYEE', '홍길동');
    setup('/courses');
    await user.click(await screen.findByRole('button', { name: '로그아웃' }));
    expect(screen.getByTestId('loc')).toHaveTextContent(/^\/courses$/);
  });

  describe('상단 바 메뉴', () => {
    it('비로그인: 교육과정과 로그인만 보인다', () => {
      setup('/courses');
      expect(screen.getByRole('link', { name: '교육과정' })).toBeInTheDocument();
      expect(screen.getByRole('link', { name: '로그인' })).toBeInTheDocument();
      expect(screen.queryByRole('link', { name: '내 신청 내역' })).not.toBeInTheDocument();
      expect(screen.queryByRole('link', { name: '과정 관리' })).not.toBeInTheDocument();
      expect(screen.queryByRole('button', { name: '로그아웃' })).not.toBeInTheDocument();
    });

    it('사원: 내 신청 내역과 이름·로그아웃이 보이고 과정 관리는 없다', async () => {
      loginAs('EMPLOYEE', '홍길동');
      setup('/courses');
      expect(await screen.findByRole('link', { name: '내 신청 내역' })).toBeInTheDocument();
      expect(screen.getByText('홍길동')).toBeInTheDocument();
      expect(screen.getByRole('button', { name: '로그아웃' })).toBeInTheDocument();
      expect(screen.queryByRole('link', { name: '과정 관리' })).not.toBeInTheDocument();
      expect(screen.queryByRole('link', { name: '로그인' })).not.toBeInTheDocument();
    });

    it('관리자: 과정 관리가 보이고 로그아웃하면 사라진다', async () => {
      const user = userEvent.setup();
      loginAs('ADMIN', '관리자');
      setup('/courses');
      expect(await screen.findByRole('link', { name: '과정 관리' })).toBeInTheDocument();
      expect(screen.getByRole('link', { name: '내 신청 내역' })).toBeInTheDocument();

      await user.click(screen.getByRole('button', { name: '로그아웃' }));
      expect(screen.queryByRole('link', { name: '과정 관리' })).not.toBeInTheDocument();
      expect(screen.getByRole('link', { name: '로그인' })).toBeInTheDocument();
    });
  });

  it('로그인 상태에서 과정·회차 상태에 따라 신청 버튼이 활성 또는 마감이다', async () => {
    loginAs('EMPLOYEE', '홍길동');
    const session = (id: number, status: string) => ({
      id,
      startDate: '2099-01-01',
      place: `장소${id}`,
      capacity: 5,
      remainingSeats: 5,
      status,
    });
    const detail = (courseStatus: string, sessionStatuses: string[]) =>
      vi.mocked(useCourseDetail).mockReturnValue({
        data: {
          id: 7,
          title: 'JPA 상세',
          category: '개발',
          status: courseStatus,
          sessions: sessionStatuses.map((st, i) => session(i + 1, st)),
        } as never,
        loading: false,
        error: null,
        notFound: false,
      });

    // 과정 OPEN: 회차 OPEN은 신청, 회차 CLOSED는 마감
    detail('OPEN', ['OPEN', 'CLOSED']);
    const first = setup('/courses/7');
    expect(await screen.findByRole('button', { name: '신청' })).toBeEnabled();
    expect(screen.getAllByRole('button', { name: '신청 마감' })).toHaveLength(1);
    const rows = screen.getAllByRole('listitem');
    expect(within(rows[0]).getByRole('button', { name: '신청' })).toBeEnabled();
    expect(within(rows[1]).getByRole('button', { name: '신청 마감' })).toBeDisabled();
    first.unmount();

    // 과정 CLOSED: 회차가 OPEN이어도 모두 마감
    detail('CLOSED', ['OPEN', 'OPEN']);
    setup('/courses/7');
    expect(await screen.findAllByRole('button', { name: '신청 마감' })).toHaveLength(2);
    expect(screen.queryByRole('button', { name: '신청' })).not.toBeInTheDocument();
  });

  it('신청하면 상세를 다시 불러오라고 reloadKey를 올린다', async () => {
    const user = userEvent.setup();
    loginAs('EMPLOYEE', '홍길동');
    const enroll = vi.fn().mockResolvedValue({ id: 1, status: 'CONFIRMED' });
    vi.mocked(useEnroll).mockReturnValue({ pending: false, error: null, enroll, reset: vi.fn() });
    setup('/courses/7');

    await user.click(await screen.findByRole('button', { name: '신청' }));

    expect(enroll).toHaveBeenCalledWith(10);
    expect(await screen.findByText('확정되었습니다.')).toBeInTheDocument();
    expect(vi.mocked(useCourseDetail)).toHaveBeenLastCalledWith(7, 1);
  });
});
