import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { TOKEN_STORAGE_KEY, UNAUTHORIZED_EVENT, authApi, tokenStore } from '@eduhub/api-client';
import { AuthProvider } from './AuthContext';
import { useAuth } from './useAuth';

vi.mock('@eduhub/api-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@eduhub/api-client')>()),
  authApi: { login: vi.fn(), me: vi.fn() },
}));

function Probe() {
  const { status, user, expired, logout } = useAuth();
  const loc = useLocation();
  return (
    <div>
      <span data-testid="status">{status}</span>
      <span data-testid="expired">{String(expired)}</span>
      <button onClick={logout}>logout</button>
      <span data-testid="user">{user?.name ?? ''}</span>
      <span data-testid="path">{loc.pathname}</span>
      <span data-testid="from">{(loc.state as { from?: string } | null)?.from ?? ''}</span>
    </div>
  );
}

function setup(initial: string) {
  return render(
    <MemoryRouter initialEntries={[initial]}>
      <AuthProvider>
        <Routes>
          <Route path="*" element={<Probe />} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

function fire() {
  act(() => {
    window.dispatchEvent(new CustomEvent(UNAUTHORIZED_EVENT));
  });
}

describe('AuthProvider', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.mocked(authApi.me).mockReset();
  });

  it('UNAUTHORIZED 이벤트가 오면 /login으로 보내고 원래 위치를 기억한다', () => {
    setup('/my/enrollments?page=2');
    fire();
    expect(screen.getByTestId('path')).toHaveTextContent('/login');
    expect(screen.getByTestId('from')).toHaveTextContent('/my/enrollments?page=2');
  });

  it('이벤트가 두 번 와도 원래 위치를 유지한다', () => {
    setup('/courses/3');
    fire();
    fire();
    expect(screen.getByTestId('from')).toHaveTextContent('/courses/3');
  });

  it('이미 /login이면 이동하지 않는다', () => {
    setup('/login');
    fire();
    expect(screen.getByTestId('path')).toHaveTextContent('/login');
    expect(screen.getByTestId('from')).toBeEmptyDOMElement();
  });

  it('저장된 토큰이 있고 me가 성공하면 authenticated가 된다', async () => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id: 1, name: '저장됨', role: 'EMPLOYEE' },
    });
    vi.mocked(authApi.me).mockResolvedValue({
      data: { id: 1, name: '서버', role: 'EMPLOYEE' },
    } as never);
    setup('/courses');
    expect(screen.getByTestId('status')).toHaveTextContent('checking');
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('authenticated'));
    expect(screen.getByTestId('user')).toHaveTextContent('서버');
  });

  it('me가 401이면(인터셉터 이벤트 포함) expired와 /login 이동, from을 기록한다', async () => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id: 1, name: '저장됨' },
    });
    // 실제 흐름처럼 비동기로: 인터셉터가 이벤트를 먼저 보내고 그 뒤 요청 Promise가 reject된다.
    vi.mocked(authApi.me).mockImplementation(async () => {
      await Promise.resolve();
      window.dispatchEvent(new CustomEvent(UNAUTHORIZED_EVENT));
      throw { isAxiosError: true, response: { status: 401 } };
    });
    setup('/my/enrollments');
    await waitFor(() => expect(screen.getByTestId('path')).toHaveTextContent('/login'));
    expect(screen.getByTestId('expired')).toHaveTextContent('true');
    expect(screen.getByTestId('from')).toHaveTextContent('/my/enrollments');
    expect(screen.getByTestId('status')).toHaveTextContent('anonymous');
  });

  it('me가 401인데 인터셉터 이벤트가 없으면(checking) 폴백으로 종료하되 저장된 토큰은 지우지 않는다', async () => {
    tokenStore.save({ accessToken: 't', expiresIn: 3600, user: { id: 1, name: '저장됨' } });
    vi.mocked(authApi.me).mockImplementation(async () => {
      await Promise.resolve();
      // 보낸 토큰과 달라진 저장 토큰(다른 탭 로그인)이라 인터셉터 이벤트가 없다.
      tokenStore.save({ accessToken: 'other', expiresIn: 3600, user: { id: 2, name: '다른사람' } });
      throw { isAxiosError: true, response: { status: 401 } };
    });
    setup('/my/enrollments');
    await waitFor(() => expect(screen.getByTestId('path')).toHaveTextContent('/login'));
    expect(screen.getByTestId('expired')).toHaveTextContent('true');
    expect(screen.getByTestId('from')).toHaveTextContent('/my/enrollments');
    expect(screen.getByTestId('status')).toHaveTextContent('anonymous');
    expect(tokenStore.get()?.accessToken).toBe('other');
  });

  it('me가 401이 아닌 이유로 실패하면 이동 없이 authenticated를 유지한다', async () => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id: 1, name: '저장됨' },
    });
    vi.mocked(authApi.me).mockRejectedValue({
      isAxiosError: true,
      response: { status: 503 },
    });
    setup('/courses');
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('authenticated'));
    expect(screen.getByTestId('path')).toHaveTextContent('/courses');
    expect(screen.getByTestId('user')).toHaveTextContent('저장됨');
    expect(tokenStore.get()).not.toBeNull();
  });

  it('logout()은 토큰과 user를 지운다', async () => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id: 1, name: '저장됨' },
    });
    vi.mocked(authApi.me).mockResolvedValue({
      data: { id: 1, name: '서버' },
    } as never);
    setup('/courses');
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('authenticated'));
    act(() => screen.getByText('logout').click());
    expect(screen.getByTestId('status')).toHaveTextContent('anonymous');
    expect(screen.getByTestId('user')).toBeEmptyDOMElement();
    expect(tokenStore.get()).toBeNull();
  });

  it('다른 탭에서 토큰이 지워지면 expired와 /login 이동', async () => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id: 1, name: '저장됨' },
    });
    vi.mocked(authApi.me).mockResolvedValue({
      data: { id: 1, name: '서버' },
    } as never);
    setup('/my/enrollments');
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('authenticated'));
    localStorage.clear();
    act(() => {
      fireEvent(
        window,
        new StorageEvent('storage', {
          key: TOKEN_STORAGE_KEY,
          oldValue: 't',
          newValue: null,
        }),
      );
    });
    expect(screen.getByTestId('path')).toHaveTextContent('/login');
    expect(screen.getByTestId('expired')).toHaveTextContent('true');
    expect(screen.getByTestId('from')).toHaveTextContent('/my/enrollments');
  });

  it('다른 탭에서 다른 계정으로 바뀌면 같은 처리를 하되 새 세션은 지우지 않는다', async () => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id: 1, name: '저장됨' },
    });
    vi.mocked(authApi.me).mockResolvedValue({
      data: { id: 1, name: '서버' },
    } as never);
    setup('/courses');
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('authenticated'));
    tokenStore.save({
      accessToken: 'other',
      expiresIn: 3600,
      user: { id: 2, name: '다른사람' },
    });
    act(() => {
      fireEvent(
        window,
        new StorageEvent('storage', {
          key: TOKEN_STORAGE_KEY,
          oldValue: 't',
          newValue: 'other',
        }),
      );
    });
    expect(screen.getByTestId('path')).toHaveTextContent('/login');
    expect(screen.getByTestId('expired')).toHaveTextContent('true');
    expect(tokenStore.get()?.accessToken).toBe('other');
  });

  describe('만료 타이머', () => {
    afterEach(() => {
      vi.useRealTimers();
    });

    it('만료 시각에 도달하면 expired와 /login 이동', () => {
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] });
      tokenStore.save({
        accessToken: 't',
        expiresIn: 60,
        user: { id: 1, name: '저장됨' },
      });
      vi.mocked(authApi.me).mockReturnValue(new Promise(() => {}) as never);
      setup('/courses/3');
      act(() => {
        vi.advanceTimersByTime(59_000);
      });
      expect(screen.getByTestId('path')).toHaveTextContent('/courses/3');
      act(() => {
        vi.advanceTimersByTime(2_000);
      });
      expect(screen.getByTestId('path')).toHaveTextContent('/login');
      expect(screen.getByTestId('expired')).toHaveTextContent('true');
      expect(screen.getByTestId('from')).toHaveTextContent('/courses/3');
    });
    it('만료까지 setTimeout 상한보다 길면 상한에서 끝내지 않고 다시 예약한다', () => {
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] });
      tokenStore.save({ accessToken: 't', expiresIn: 3_000_000, user: { id: 1, name: '저장됨' } });
      vi.mocked(authApi.me).mockReturnValue(new Promise(() => {}) as never);
      setup('/courses');
      act(() => {
        vi.advanceTimersByTime(2_147_483_647);
      });
      expect(screen.getByTestId('path')).toHaveTextContent('/courses');
      act(() => {
        vi.advanceTimersByTime(3_000_000_000 - 2_147_483_647 + 1_000);
      });
      expect(screen.getByTestId('path')).toHaveTextContent('/login');
    });
  });
});
