import type { MyEnrollmentResponse } from '@eduhub/api-client';
import { act, renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { enrollmentApi, tokenStore } from '@eduhub/api-client';
import { ApiError } from '@eduhub/ui';
import { useMyEnrollments } from './useMyEnrollments';

vi.mock('@eduhub/api-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@eduhub/api-client')>()),
  enrollmentApi: { myEnrollments: vi.fn() },
}));

const setUser = (id: number) =>
  act(() => {
    tokenStore.save({
      accessToken: 't',
      expiresIn: 3600,
      user: { id, employeeNo: 'E' + id, name: '사용자' + id, role: 'USER' },
    });
  });

const listMock = vi.mocked(enrollmentApi.myEnrollments);
type Res = Awaited<ReturnType<typeof enrollmentApi.myEnrollments>>;

const item = (id: number, status: MyEnrollmentResponse['status']): MyEnrollmentResponse => ({
  enrollmentId: id,
  sessionId: 10,
  courseId: 1,
  courseTitle: 'JPA 기초',
  status,
});

describe('useMyEnrollments', () => {
  beforeEach(() => {
    listMock.mockReset();
    localStorage.clear();
    setUser(1);
  });

  it('status 필터를 그대로 전달하고 내역을 불러온다', async () => {
    listMock.mockResolvedValue({ data: [item(1, 'WAITING')] } as Res);
    const { result } = renderHook(() => useMyEnrollments('WAITING'));

    expect(result.current.loading).toBe(true);
    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(listMock).toHaveBeenCalledWith({ status: 'WAITING' });
    expect(result.current.data).toEqual([item(1, 'WAITING')]);
    expect(result.current.error).toBeNull();
  });

  it('필터가 없으면 status 없이 호출한다', async () => {
    listMock.mockResolvedValue({ data: [] } as unknown as Res);
    const { result } = renderHook(() => useMyEnrollments());
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(listMock).toHaveBeenCalledWith({ status: undefined });
  });

  it('서버 오류를 ApiError로 바꿔 message와 code를 보존한다', async () => {
    listMock.mockRejectedValue({
      response: {
        data: { code: 'CONFLICT', message: '충돌했습니다.' },
      },
    });
    const { result } = renderHook(() => useMyEnrollments());
    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.error).toBeInstanceOf(ApiError);
    expect(result.current.error?.message).toBe('충돌했습니다.');
    expect(result.current.error?.code).toBe('CONFLICT');
  });

  it('필터를 바꾸면 늦게 도착한 이전 응답을 무시한다', async () => {
    let resolveOld!: (v: Res) => void;
    listMock.mockReturnValueOnce(new Promise<Res>((r) => (resolveOld = r)));
    listMock.mockResolvedValueOnce({ data: [item(2, 'CONFIRMED')] } as Res);

    const { result, rerender } = renderHook(({ s }) => useMyEnrollments(s), {
      initialProps: { s: 'WAITING' as 'WAITING' | 'CONFIRMED' },
    });
    rerender({ s: 'CONFIRMED' });
    await waitFor(() => expect(result.current.data).toEqual([item(2, 'CONFIRMED')]));

    await act(async () => {
      resolveOld({ data: [item(1, 'WAITING')] } as Res);
    });

    expect(result.current.data).toEqual([item(2, 'CONFIRMED')]);
    expect(result.current.loading).toBe(false);
  });

  it('reload하면 다시 조회한다', async () => {
    listMock.mockResolvedValueOnce({ data: [item(1, 'CONFIRMED')] } as Res);
    listMock.mockResolvedValueOnce({ data: [item(1, 'CANCELLED')] } as Res);
    const { result } = renderHook(() => useMyEnrollments('CONFIRMED'));
    await waitFor(() => expect(result.current.loading).toBe(false));

    act(() => result.current.reload());
    await waitFor(() => expect(result.current.data).toEqual([item(1, 'CANCELLED')]));
    expect(listMock).toHaveBeenCalledTimes(2);
    expect(listMock).toHaveBeenNthCalledWith(2, { status: 'CONFIRMED' });
  });

  it('enabled가 false면 조회하지 않는다', async () => {
    const { result } = renderHook(() => useMyEnrollments(undefined, { enabled: false }));
    expect(result.current.loading).toBe(false);
    expect(listMock).not.toHaveBeenCalled();
    expect(result.current.data).toEqual([]);
  });

  it('네트워크 오류(response 없음)는 message가 있는 ApiError가 된다', async () => {
    listMock.mockRejectedValue(new Error('Network Error'));
    const { result } = renderHook(() => useMyEnrollments());
    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.error).toBeInstanceOf(ApiError);
    expect(result.current.error?.message).toBe('Network Error');
  });

  it('401 응답의 code를 보존한다', async () => {
    listMock.mockRejectedValue({
      response: { status: 401, data: { code: 'UNAUTHORIZED', message: '인증이 필요합니다.' } },
    });
    const { result } = renderHook(() => useMyEnrollments());
    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.error?.code).toBe('UNAUTHORIZED');
  });

  it('진행 중에 enabled를 false로 바꾸면 늦은 응답을 무시한다', async () => {
    let resolve!: (v: Res) => void;
    listMock.mockReturnValueOnce(new Promise<Res>((r) => (resolve = r)));
    const { result, rerender } = renderHook(({ enabled }) => useMyEnrollments(undefined, { enabled }), {
      initialProps: { enabled: true },
    });
    expect(result.current.loading).toBe(true);

    rerender({ enabled: false });
    await act(async () => {
      resolve({ data: [item(1, 'CONFIRMED')] } as Res);
    });

    expect(result.current.data).toEqual([]);
    expect(result.current.loading).toBe(false);
  });

  it('enabled가 false에서 true로 바뀐 첫 렌더부터 loading이 true다', async () => {
    listMock.mockResolvedValue({ data: [item(1, 'CONFIRMED')] } as Res);
    const seen: boolean[] = [];
    const { result, rerender } = renderHook(
      ({ enabled }) => {
        const r = useMyEnrollments(undefined, { enabled });
        seen.push(r.loading);
        return r;
      },
      { initialProps: { enabled: false } },
    );
    expect(result.current.loading).toBe(false);

    seen.length = 0;
    rerender({ enabled: true });
    expect(seen[0]).toBe(true);
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.data).toEqual([item(1, 'CONFIRMED')]);
  });

  it('status를 바꾸면 새 응답이 올 때까지 이전 data를 유지하고 loading이 true다', async () => {
    let resolveNew!: (v: Res) => void;
    listMock.mockResolvedValueOnce({ data: [item(1, 'WAITING')] } as Res);
    listMock.mockReturnValueOnce(new Promise<Res>((r) => (resolveNew = r)));
    const { result, rerender } = renderHook(({ s }) => useMyEnrollments(s), {
      initialProps: { s: 'WAITING' as 'WAITING' | 'CONFIRMED' },
    });
    await waitFor(() => expect(result.current.loading).toBe(false));

    rerender({ s: 'CONFIRMED' });
    expect(result.current.loading).toBe(true);
    expect(result.current.data).toEqual([item(1, 'WAITING')]);

    await act(async () => {
      resolveNew({ data: [item(2, 'CONFIRMED')] } as Res);
    });
    expect(result.current.data).toEqual([item(2, 'CONFIRMED')]);
    expect(result.current.loading).toBe(false);
  });

  it('껐다 다시 켠 첫 렌더에서 loading이 true이고 이전 data가 보이지 않는다', async () => {
    listMock.mockResolvedValueOnce({ data: [item(1, 'CONFIRMED')] } as Res);
    let resolveNew!: (v: Res) => void;
    listMock.mockReturnValueOnce(new Promise<Res>((r) => (resolveNew = r)));
    const seen: Array<{ loading: boolean; data: MyEnrollmentResponse[] }> = [];
    const { result, rerender } = renderHook(
      ({ enabled }) => {
        const r = useMyEnrollments(undefined, { enabled });
        seen.push({ loading: r.loading, data: r.data });
        return r;
      },
      { initialProps: { enabled: true } },
    );
    await waitFor(() => expect(result.current.data).toEqual([item(1, 'CONFIRMED')]));

    rerender({ enabled: false });
    await waitFor(() => expect(result.current.data).toEqual([]));

    seen.length = 0;
    rerender({ enabled: true });
    expect(seen[0]).toEqual({ loading: true, data: [] });

    await act(async () => {
      resolveNew({ data: [item(2, 'CONFIRMED')] } as Res);
    });
    expect(result.current.loading).toBe(false);
    expect(result.current.data).toEqual([item(2, 'CONFIRMED')]);
  });

  it('필터를 A→B→A로 바꾸면 B 응답 전에 돌아온 A도 loading이 true다', async () => {
    listMock.mockResolvedValueOnce({ data: [item(1, 'WAITING')] } as Res);
    listMock.mockReturnValueOnce(new Promise<Res>(() => undefined));
    listMock.mockReturnValueOnce(new Promise<Res>(() => undefined));
    const { result, rerender } = renderHook(({ s }) => useMyEnrollments(s), {
      initialProps: { s: 'WAITING' as 'WAITING' | 'CONFIRMED' },
    });
    await waitFor(() => expect(result.current.loading).toBe(false));

    rerender({ s: 'CONFIRMED' });
    rerender({ s: 'WAITING' });
    expect(result.current.loading).toBe(true);
  });

  it('사용자가 바뀌면 첫 렌더부터 이전 사용자의 data가 보이지 않고 다시 조회한다', async () => {
    listMock.mockResolvedValueOnce({ data: [item(1, 'CONFIRMED')] } as Res);
    listMock.mockReturnValueOnce(new Promise<Res>(() => undefined));
    const seen: Array<{ loading: boolean; data: MyEnrollmentResponse[] }> = [];
    const { result, rerender } = renderHook(() => {
      const r = useMyEnrollments('CONFIRMED');
      seen.push({ loading: r.loading, data: r.data });
      return r;
    }, {});
    await waitFor(() => expect(result.current.data).toEqual([item(1, 'CONFIRMED')]));

    seen.length = 0;
    setUser(2);
    rerender();
    expect(seen[0]).toEqual({ loading: true, data: [] });
    expect(result.current.loading).toBe(true);
    expect(listMock).toHaveBeenCalledTimes(2);
  });

  // 한계: React 18은 언마운트된 컴포넌트의 setState 경고를 내지 않는다. 이 테스트는 "오류·경고 없음"만 확인하며,
  // 언마운트 후 상태 갱신을 막는 가드 자체를 검증하지는 못한다.
  it('언마운트 뒤에 resolve·reject돼도 오류나 경고가 없다', async () => {
    const spy = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    let resolve!: (v: Res) => void;
    listMock.mockReturnValueOnce(new Promise<Res>((r) => (resolve = r)));
    const first = renderHook(() => useMyEnrollments());
    first.unmount();
    await act(async () => {
      resolve({ data: [] } as unknown as Res);
    });

    let reject!: (e: unknown) => void;
    listMock.mockReturnValueOnce(new Promise<Res>((_, rej) => (reject = rej)));
    const second = renderHook(() => useMyEnrollments());
    second.unmount();
    await act(async () => {
      reject(new Error('late'));
    });

    expect(spy).not.toHaveBeenCalled();
    spy.mockRestore();
  });
});
