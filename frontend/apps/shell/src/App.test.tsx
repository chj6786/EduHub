import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from './App';
import { authApi, tokenStore } from '@eduhub/api-client';
import { AuthProvider } from './auth/AuthContext';

// remote 화면은 가짜로 바꾼다. 업무 화면 자체의 검증은 각 remote 쪽 테스트 몫이다(D-37).
vi.mock('@eduhub/api-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@eduhub/api-client')>()),
  authApi: { login: vi.fn(), me: vi.fn() },
}));
vi.mock('courseMfe/CourseListPage', () => ({
  default: ({ onSelectCourse }: { onSelectCourse?: (id: number) => void }) => (
    <div>
      <h1>교육과정</h1>
      <button onClick={() => onSelectCourse?.(7)}>JPA 기초</button>
    </div>
  ),
}));
vi.mock('courseMfe/CourseDetailPage', () => ({
  default: ({
    courseId,
    onBack,
    reloadKey,
    renderSessionAction,
  }: {
    courseId: number;
    onBack: () => void;
    reloadKey: number;
    renderSessionAction: (s: object, c: object) => React.ReactNode;
  }) => (
    <div>
      <h1>{`JPA 상세 ${courseId}`}</h1>
      <span data-testid="reload-key">{reloadKey}</span>
      <button onClick={onBack}>과정 목록으로</button>
      {renderSessionAction({ id: 10, startDate: '2099-01-01', status: 'OPEN' }, { status: 'OPEN' })}
    </div>
  ),
}));
vi.mock('courseMfe/AdminCoursePage', () => ({ default: () => <div>관리자 화면</div> }));
vi.mock('enrollmentMfe/MyEnrollmentsPage', () => ({ default: () => <h1>내 신청 내역</h1> }));
vi.mock('enrollmentMfe/RosterPage', () => ({ default: () => <div>명단 화면</div> }));
vi.mock('enrollmentMfe/EnrollButton', () => ({
  EnrollButton: (p: { sessionId: number; startDate: string; sessionStatus: string; courseStatus: string }) => (
    <div data-testid="enroll-button">{`${p.sessionId}|${p.startDate}|${p.sessionStatus}|${p.courseStatus}`}</div>
  ),
  EnrollmentStatusProvider: ({ children, onEnrolled }: { children: React.ReactNode; onEnrolled: () => void }) => (
    <div>
      <button onClick={onEnrolled}>신청됨 알림</button>
      {children}
    </div>
  ),
}));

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
  });

  it('/ 는 과정 목록으로 간다', async () => {
    setup('/');
    expect(await screen.findByRole('heading', { name: '교육과정' })).toBeInTheDocument();
  });

  it('목록에서 상세로 갔다가 뒤로 돌아온다', async () => {
    const user = userEvent.setup();
    setup('/courses');

    await user.click(await screen.findByRole('button', { name: 'JPA 기초' }));
    expect(await screen.findByRole('heading', { name: /^JPA 상세 7/ })).toBeInTheDocument();
    expect(screen.getByTestId('reload-key')).toHaveTextContent('0');

    await user.click(screen.getByRole('button', { name: /과정 목록으로/ }));
    expect(await screen.findByRole('heading', { name: '교육과정' })).toBeInTheDocument();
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
    await user.click(await screen.findByRole('button', { name: /과정 목록으로/ }));
    expect(screen.getByTestId('loc')).toHaveTextContent(/^\/courses$/);
  });

  it('목록을 거쳐 들어오면 뒤로 가기는 쿼리가 있는 이전 목록으로 간다', async () => {
    const user = userEvent.setup();
    setup('/courses?keyword=JPA&page=2');
    await user.click(await screen.findByRole('button', { name: 'JPA 기초' }));
    expect(screen.getByTestId('loc')).toHaveTextContent('/courses/7');
    await user.click(screen.getByRole('button', { name: /과정 목록으로/ }));
    expect(screen.getByTestId('loc')).toHaveTextContent('/courses?keyword=JPA&page=2');
  });

  it('/my/enrollments: 비로그인이면 /login으로 간다', () => {
    setup('/my/enrollments');
    expect(screen.getByTestId('loc')).toHaveTextContent('/login');
  });

  it('/my/enrollments: 로그인하면 내 신청 내역 화면을 보인다', async () => {
    loginAs('EMPLOYEE', '홍길동');
    setup('/my/enrollments');
    expect(await screen.findByRole('heading', { name: '내 신청 내역' })).toBeInTheDocument();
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

  it('상세 라우트가 신청 버튼 슬롯에 회차·과정 상태를 넘긴다', async () => {
    setup('/courses/7');
    expect(await screen.findByTestId('enroll-button')).toHaveTextContent('10|2099-01-01|OPEN|OPEN');
  });

  it('신청하면 상세를 다시 불러오라고 reloadKey를 올린다', async () => {
    const user = userEvent.setup();
    setup('/courses/7');
    expect(await screen.findByTestId('reload-key')).toHaveTextContent('0');
    await user.click(screen.getByRole('button', { name: '신청됨 알림' }));
    expect(screen.getByTestId('reload-key')).toHaveTextContent('1');
  });
});
