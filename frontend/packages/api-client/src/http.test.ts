import { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { http, UNAUTHORIZED_EVENT } from './http';
import { tokenStore } from './tokenStore';

const user = { id: 1, employeeNo: 'E001', name: '홍길동', role: 'USER' };
const originalAdapter = http.defaults.adapter;
let seen: InternalAxiosRequestConfig | undefined;

// 네트워크 대신 테스트용 어댑터로 지정한 상태 코드를 돌려준다.
function respondWith(status: number): void {
  const adapter: AxiosAdapter = (config) => {
    seen = config;
    const response = { data: {}, status, statusText: '', headers: {}, config };
    if (status >= 400) {
      return Promise.reject(new AxiosError('fail', String(status), config, null, response));
    }
    return Promise.resolve(response);
  };
  http.defaults.adapter = adapter;
}

describe('http 인터셉터', () => {
  const listener = vi.fn();

  beforeEach(() => {
    localStorage.clear();
    seen = undefined;
    listener.mockClear();
    window.addEventListener(UNAUTHORIZED_EVENT, listener);
  });

  afterEach(() => {
    window.removeEventListener(UNAUTHORIZED_EVENT, listener);
    http.defaults.adapter = originalAdapter;
  });

  it('토큰이 있으면 Authorization 헤더를 붙인다', async () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user });
    respondWith(200);
    await http.get('/api/courses');
    expect(seen?.headers.get('Authorization')).toBe('Bearer tok');
  });

  it('토큰이 없으면 헤더를 붙이지 않는다', async () => {
    respondWith(200);
    await http.get('/api/courses');
    expect(seen?.headers.get('Authorization')).toBeFalsy();
  });

  it('토큰을 실은 요청이 401이면 토큰을 지우고 이벤트를 보낸다', async () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user });
    respondWith(401);
    await expect(http.get('/api/enrollments/me')).rejects.toBeTruthy();
    expect(tokenStore.get()).toBeNull();
    expect(listener).toHaveBeenCalledTimes(1);
  });

  it('로그인 요청의 401은 이벤트를 보내지 않고 토큰도 유지한다', async () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user });
    respondWith(401);
    await expect(http.post('/api/auth/login', {})).rejects.toBeTruthy();
    expect(tokenStore.get()).not.toBeNull();
    expect(listener).not.toHaveBeenCalled();
  });

  it('토큰 없는 요청의 401은 이벤트를 보내지 않는다', async () => {
    respondWith(401);
    await expect(http.get('/api/courses')).rejects.toBeTruthy();
    expect(listener).not.toHaveBeenCalled();
  });

  it('403은 토큰을 유지하고 이벤트를 보내지 않는다', async () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user });
    respondWith(403);
    await expect(http.get('/api/admin/x')).rejects.toBeTruthy();
    expect(tokenStore.get()).not.toBeNull();
    expect(listener).not.toHaveBeenCalled();
  });

  it('다른 출처 절대 URL이면 헤더를 붙이지 않는다', async () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user });
    respondWith(200);
    await http.get('https://other.example.com/api/courses');
    expect(seen?.headers.get('Authorization')).toBeFalsy();
  });

  it('만료된 토큰은 헤더에 붙지 않는다', async () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 0, user });
    respondWith(200);
    await http.get('/api/courses');
    expect(seen?.headers.get('Authorization')).toBeFalsy();
    tokenStore.save({ accessToken: 'tok', expiresIn: -10, user });
    await http.get('/api/courses');
    expect(seen?.headers.get('Authorization')).toBeFalsy();
  });

  it('절대 URL과 쿼리가 붙은 로그인 요청도 로그인으로 판정한다', async () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user });
    respondWith(401);
    await expect(http.post(`${window.location.origin}/api/auth/login`, {})).rejects.toBeTruthy();
    await expect(http.post('/api/auth/login?x=1', {})).rejects.toBeTruthy();
    expect(tokenStore.get()).not.toBeNull();
    expect(listener).not.toHaveBeenCalled();
  });

  it('오래된 토큰으로 보낸 요청의 401은 새 저장 토큰을 지우지 않는다', async () => {
    tokenStore.save({ accessToken: 'A', expiresIn: 60, user });
    http.defaults.adapter = (config) => {
      // 응답이 오기 전에 다른 세션(토큰 B)으로 바뀐다.
      tokenStore.save({ accessToken: 'B', expiresIn: 60, user });
      return Promise.reject(
        new AxiosError('fail', '401', config, null, { data: {}, status: 401, statusText: '', headers: {}, config }),
      );
    };
    await expect(http.get('/api/enrollments/me')).rejects.toBeTruthy();
    expect(tokenStore.get()?.accessToken).toBe('B');
    expect(listener).not.toHaveBeenCalled();
  });

  it('동시 401이 여러 개여도 이벤트는 한 번만 보낸다', async () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user });
    respondWith(401);
    await Promise.allSettled([http.get('/api/a'), http.get('/api/b')]);
    expect(listener).toHaveBeenCalledTimes(1);
    expect(tokenStore.get()).toBeNull();
  });
});
