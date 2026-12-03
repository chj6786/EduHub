import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { authApi, tokenStore } from '@eduhub/api-client';
import { AuthProvider } from './AuthContext';
import { RequireAuth } from './RequireAuth';

vi.mock('@eduhub/api-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@eduhub/api-client')>()),
  authApi: { login: vi.fn(), me: vi.fn() },
}));

function LoginProbe() {
  const loc = useLocation();
  return <div>로그인 화면 from={(loc.state as { from?: string } | null)?.from}</div>;
}

function setup(admin: boolean) {
  return render(
    <MemoryRouter initialEntries={['/admin/courses?x=1']}>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginProbe />} />
          <Route
            path="/admin/courses"
            element={
              <RequireAuth admin={admin}>
                <div>보호된 화면</div>
              </RequireAuth>
            }
          />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('RequireAuth', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.mocked(authApi.me).mockReset();
  });

  it('로그인 전이면 from을 담아 /login으로 보낸다', () => {
    setup(false);
    expect(screen.getByText('로그인 화면 from=/admin/courses?x=1')).toBeInTheDocument();
  });

  it('사원이 관리자 화면에 오면 안내를 보여 준다', async () => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id: 1, role: 'EMPLOYEE' },
    });
    vi.mocked(authApi.me).mockResolvedValue({
      data: { id: 1, role: 'EMPLOYEE' },
    } as never);
    setup(true);
    expect(await screen.findByText('관리자만 사용할 수 있는 화면입니다.')).toBeInTheDocument();
    expect(screen.queryByText('보호된 화면')).not.toBeInTheDocument();
  });

  it('관리자는 children을 본다', async () => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id: 2, role: 'ADMIN' },
    });
    vi.mocked(authApi.me).mockResolvedValue({
      data: { id: 2, role: 'ADMIN' },
    } as never);
    setup(true);
    expect(await screen.findByText('보호된 화면')).toBeInTheDocument();
  });

  it('checking 상태에서는 스피너만 보여 준다', () => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id: 1, role: 'ADMIN' },
    });
    vi.mocked(authApi.me).mockReturnValue(new Promise(() => {}) as never);
    setup(true);
    expect(screen.getByRole('progressbar')).toBeInTheDocument();
    expect(screen.queryByText('보호된 화면')).not.toBeInTheDocument();
    expect(screen.queryByText(/로그인 화면/)).not.toBeInTheDocument();
  });
});
