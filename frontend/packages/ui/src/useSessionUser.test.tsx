import { tokenStore } from '@eduhub/api-client';
import { act, renderHook } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useSessionUser } from './useSessionUser';

const user = { id: 1, employeeNo: 'E001', name: '홍길동', role: 'USER' };

describe('useSessionUser', () => {
  beforeEach(() => tokenStore.clear());

  it('저장된 세션이 없으면 null이다', () => {
    const { result } = renderHook(() => useSessionUser());
    expect(result.current).toBeNull();
  });

  it('로그인(save) 후 사용자로 갱신된다', () => {
    const { result } = renderHook(() => useSessionUser());
    act(() => tokenStore.save({ accessToken: 'tok', expiresIn: 60, user }));
    expect(result.current).toEqual(user);
  });

  it('clear 후 null로 돌아간다', () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user });
    const { result } = renderHook(() => useSessionUser());
    expect(result.current).toEqual(user);
    act(() => tokenStore.clear());
    expect(result.current).toBeNull();
  });

  it('구독자가 둘이어도 만료 토큰을 만나 렌더할 때 렌더 중 업데이트 오류가 없다', () => {
    const errorSpy = vi.spyOn(console, 'error').mockImplementation(() => {});
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user });
    const a = renderHook(() => useSessionUser());
    const b = renderHook(() => useSessionUser());
    localStorage.setItem('eduhub.expiresAt', '1');
    a.rerender();
    b.rerender();
    expect(errorSpy).not.toHaveBeenCalled();
    errorSpy.mockRestore();
  });
});
