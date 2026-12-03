import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { UNAUTHORIZED_EVENT, authApi, tokenStore } from '@eduhub/api-client';
import { AuthProvider } from './AuthContext';
import { LoginPage } from './LoginPage';

vi.mock('@eduhub/api-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@eduhub/api-client')>()),
  authApi: { login: vi.fn(), me: vi.fn() },
}));

function EnrollmentsProbe() {
  const { search } = useLocation();
  return <div>내 신청 {search}</div>;
}

function setup(entry: string | { pathname: string; state: unknown }) {
  return render(
    <MemoryRouter initialEntries={[entry]}>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/courses" element={<div>과정 목록</div>} />
          <Route path="/my/enrollments" element={<EnrollmentsProbe />} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

async function submit() {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText(/사번/), ' E001 ');
  await user.type(screen.getByLabelText(/비밀번호/), 'dummy-pw');
  await user.click(screen.getByRole('button', { name: '로그인' }));
}

const okLogin = {
  data: {
    accessToken: 't',
    expiresIn: 3600,
    user: { id: 1, name: '홍', role: 'EMPLOYEE' },
  },
};

describe('LoginPage', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.mocked(authApi.login).mockReset();
  });

  it('401이면 사번·비밀번호 오류 문구를 보여 준다', async () => {
    vi.mocked(authApi.login).mockRejectedValue({
      response: { status: 401, data: { message: 'x' } },
    });
    setup('/login');
    await submit();
    expect(await screen.findByText('사번 또는 비밀번호가 올바르지 않습니다.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '로그인' })).toBeEnabled();
    expect(screen.queryByText('로그인이 만료되었습니다. 다시 로그인해 주세요.')).not.toBeInTheDocument();
    expect(tokenStore.get()).toBeNull();
  });

  it('그 밖의 오류는 서버 message를 보여 준다', async () => {
    vi.mocked(authApi.login).mockRejectedValue({
      response: { status: 500, data: { message: '서버 문제' } },
    });
    setup('/login');
    await submit();
    expect(await screen.findByText('서버 문제')).toBeInTheDocument();
  });

  it('성공하면 from으로 이동한다', async () => {
    vi.mocked(authApi.login).mockResolvedValue(okLogin as never);
    setup({ pathname: '/login', state: { from: '/my/enrollments' } } as never);
    await submit();
    expect(await screen.findByText(/^내 신청/)).toBeInTheDocument();
    expect(authApi.login).toHaveBeenCalledWith({
      loginRequest: { employeeNo: 'E001', password: 'dummy-pw' },
    });
    expect(tokenStore.get()?.accessToken).toBe('t');
  });

  it('from이 없으면 /courses로 이동한다', async () => {
    vi.mocked(authApi.login).mockResolvedValue(okLogin as never);
    setup('/login');
    await submit();
    expect(await screen.findByText('과정 목록')).toBeInTheDocument();
  });

  it('만료되어 온 경우 안내를 보여 준다', async () => {
    setup('/login');
    act(() => {
      window.dispatchEvent(new CustomEvent(UNAUTHORIZED_EVENT));
    });
    await waitFor(() => expect(screen.getByText('로그인이 만료되었습니다. 다시 로그인해 주세요.')).toBeInTheDocument());
  });

  it.each([
    ['expiresIn이 0', { accessToken: 't', expiresIn: 0, user: { id: 1 } }],
    ['user가 없음', { accessToken: 't', expiresIn: 3600 }],
  ])('응답이 올바르지 않으면(%s) 오류 문구를 보여 주고 저장하지 않는다', async (_name, data) => {
    vi.mocked(authApi.login).mockResolvedValue({ data } as never);
    setup('/login');
    await submit();
    expect(await screen.findByText('로그인 응답이 올바르지 않습니다.')).toBeInTheDocument();
    expect(tokenStore.get()).toBeNull();
  });

  describe('저장소를 쓸 수 없을 때', () => {
    afterEach(() => {
      vi.restoreAllMocks();
    });

    it('안내 문구를 보여 주고 이동하지 않는다', async () => {
      vi.mocked(authApi.login).mockResolvedValue(okLogin as never);
      vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
        throw new Error('quota');
      });
      setup('/login');
      await submit();
      expect(
        await screen.findByText('브라우저 저장소를 사용할 수 없어 로그인을 유지할 수 없습니다.'),
      ).toBeInTheDocument();
      expect(screen.queryByText('과정 목록')).not.toBeInTheDocument();
    });
  });

  it('이미 로그인된 상태로 /login에 오면 from으로 보낸다', async () => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id: 1, name: '홍' },
    });
    vi.mocked(authApi.me).mockResolvedValue({
      data: { id: 1, name: '홍' },
    } as never);
    setup({ pathname: '/login', state: { from: '/my/enrollments' } } as never);
    expect(await screen.findByText(/^내 신청/)).toBeInTheDocument();
  });

  it('이미 로그인된 상태에서 from이 없으면 /courses로 보낸다', async () => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id: 1, name: '홍' },
    });
    vi.mocked(authApi.me).mockResolvedValue({
      data: { id: 1, name: '홍' },
    } as never);
    setup('/login');
    expect(await screen.findByText('과정 목록')).toBeInTheDocument();
  });

  it.each(['/login', '/login?x=1'])('from이 %s이면 /courses로 이동한다', async (from) => {
    vi.mocked(authApi.login).mockResolvedValue(okLogin as never);
    setup({ pathname: '/login', state: { from } } as never);
    await submit();
    expect(await screen.findByText('과정 목록')).toBeInTheDocument();
  });

  it.each(['//evil.com', 'https://evil.com', '/\\evil.com', '/login/', '/login#x', ' /my/enrollments', '/login/x?y=1'])(
    '허용되지 않는 from(%s)이면 /courses로 이동한다',
    async (from) => {
      vi.mocked(authApi.login).mockResolvedValue(okLogin as never);
      setup({ pathname: '/login', state: { from } } as never);
      await submit();
      expect(await screen.findByText('과정 목록')).toBeInTheDocument();
    },
  );

  it('쿼리가 있는 내부 경로는 그대로 이동한다', async () => {
    vi.mocked(authApi.login).mockResolvedValue(okLogin as never);
    setup({ pathname: '/login', state: { from: '/my/enrollments?status=WAITING' } } as never);
    await submit();
    expect(await screen.findByText('내 신청 ?status=WAITING')).toBeInTheDocument();
  });
});
