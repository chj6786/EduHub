import type { RosterResponse } from '@eduhub/api-client';
import { act, renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { enrollmentAdminApi } from '@eduhub/api-client';
import { ApiError } from '@eduhub/ui';
import { useRoster } from './useRoster';

vi.mock('@eduhub/api-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@eduhub/api-client')>()),
  enrollmentAdminApi: { roster: vi.fn() },
}));

const rosterMock = vi.mocked(enrollmentAdminApi.roster);
type Res = Awaited<ReturnType<typeof enrollmentAdminApi.roster>>;

const body = (sessionId: number): RosterResponse => ({ sessionId, confirmed: [], waiting: [] });

describe('useRoster', () => {
  beforeEach(() => {
    rosterMock.mockReset();
  });

  it('sessionId를 전달하고 응답을 그대로 돌려준다', async () => {
    rosterMock.mockResolvedValue({ data: body(10) } as Res);
    const { result } = renderHook(() => useRoster(10));

    expect(result.current.loading).toBe(true);
    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(rosterMock).toHaveBeenCalledWith({ sessionId: 10 });
    expect(result.current.data).toEqual(body(10));
    expect(result.current.error).toBeNull();
  });

  it('403 FORBIDDEN을 ApiError로 바꾸고 code를 보존한다', async () => {
    rosterMock.mockRejectedValue({
      response: { status: 403, data: { code: 'FORBIDDEN', message: '권한이 없습니다.' } },
    });
    const { result } = renderHook(() => useRoster(10));

    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.error).toBeInstanceOf(ApiError);
    expect(result.current.error?.code).toBe('FORBIDDEN');
    expect(result.current.data).toBeNull();
  });

  it('409 서버 message를 보존한다', async () => {
    rosterMock.mockRejectedValue({
      response: { status: 409, data: { code: 'CONFLICT', message: '서버가 준 메시지' } },
    });
    const { result } = renderHook(() => useRoster(10));

    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.error?.message).toBe('서버가 준 메시지');
    expect(result.current.error?.code).toBe('CONFLICT');
  });

  it('sessionId가 바뀐 뒤 늦게 도착한 이전 응답은 무시한다', async () => {
    let resolveFirst!: (v: Res) => void;
    rosterMock.mockReturnValueOnce(new Promise<Res>((r) => (resolveFirst = r)));
    rosterMock.mockResolvedValueOnce({ data: body(11) } as Res);
    const { result, rerender } = renderHook(({ id }) => useRoster(id), { initialProps: { id: 10 } });

    rerender({ id: 11 });
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.data?.sessionId).toBe(11);

    await act(async () => {
      resolveFirst({ data: body(10) } as Res);
    });

    expect(result.current.data?.sessionId).toBe(11);
    expect(result.current.loading).toBe(false);
  });

  it('sessionId가 바뀐 뒤 늦게 실패한 이전 응답도 무시한다', async () => {
    let rejectFirst!: (e: unknown) => void;
    rosterMock.mockReturnValueOnce(new Promise<Res>((_, rej) => (rejectFirst = rej)));
    rosterMock.mockResolvedValueOnce({ data: body(11) } as Res);
    const { result, rerender } = renderHook(({ id }) => useRoster(id), { initialProps: { id: 10 } });

    rerender({ id: 11 });
    await waitFor(() => expect(result.current.loading).toBe(false));
    await act(async () => {
      rejectFirst({ response: { data: { code: 'FORBIDDEN', message: '늦은 오류' } } });
    });

    expect(result.current.error).toBeNull();
    expect(result.current.data?.sessionId).toBe(11);
  });

  it('sessionId를 바꾸면 첫 렌더부터 이전 회차 명단을 내보내지 않는다', async () => {
    rosterMock.mockResolvedValueOnce({ data: body(10) } as Res);
    rosterMock.mockReturnValueOnce(new Promise<Res>(() => undefined));
    const renders: Array<{ id: number; data: RosterResponse | null }> = [];
    const { result, rerender } = renderHook(
      ({ id }) => {
        const r = useRoster(id);
        renders.push({ id, data: r.data });
        return r;
      },
      { initialProps: { id: 10 } },
    );
    await waitFor(() => expect(result.current.data?.sessionId).toBe(10));

    renders.length = 0;
    rerender({ id: 11 });

    expect(renders.length).toBeGreaterThan(0);
    expect(renders.filter((r) => r.id === 11).every((r) => r.data === null)).toBe(true);
    expect(result.current.loading).toBe(true);
  });

  it('sessionId를 바꾸면 첫 렌더부터 이전 회차 오류를 내보내지 않는다', async () => {
    rosterMock.mockRejectedValueOnce({ response: { status: 403, data: { code: 'FORBIDDEN', message: 'x' } } });
    rosterMock.mockReturnValueOnce(new Promise<Res>(() => undefined));
    const renders: Array<{ id: number; error: unknown }> = [];
    const { result, rerender } = renderHook(
      ({ id }) => {
        const r = useRoster(id);
        renders.push({ id, error: r.error });
        return r;
      },
      { initialProps: { id: 10 } },
    );
    await waitFor(() => expect(result.current.error?.code).toBe('FORBIDDEN'));

    renders.length = 0;
    rerender({ id: 11 });

    expect(renders.filter((r) => r.id === 11).every((r) => r.error === null)).toBe(true);
  });

  it('같은 회차를 reload하는 동안에는 기존 명단을 유지하고, reload가 실패하면 명단을 비운다', async () => {
    rosterMock.mockResolvedValueOnce({ data: body(10) } as Res);
    let rejectReload!: (e: unknown) => void;
    rosterMock.mockReturnValueOnce(new Promise<Res>((_, rej) => (rejectReload = rej)));
    const { result } = renderHook(() => useRoster(10));
    await waitFor(() => expect(result.current.data?.sessionId).toBe(10));

    act(() => result.current.reload());
    expect(result.current.loading).toBe(true);
    expect(result.current.data?.sessionId).toBe(10);

    await act(async () => {
      rejectReload({ response: { status: 403, data: { code: 'FORBIDDEN', message: 'x' } } });
    });
    expect(result.current.data).toBeNull();
    expect(result.current.error?.code).toBe('FORBIDDEN');
    expect(result.current.loading).toBe(false);
  });

  it('A→B→A로 돌아와도 새 응답 전까지 이전 A 명단을 내보내지 않고 loading이다', async () => {
    let resolveB!: (v: Res) => void;
    let resolveA2!: (v: Res) => void;
    rosterMock.mockResolvedValueOnce({ data: body(10) } as Res);
    rosterMock.mockReturnValueOnce(new Promise<Res>((r) => (resolveB = r)));
    rosterMock.mockReturnValueOnce(new Promise<Res>((r) => (resolveA2 = r)));
    const renders: Array<{ id: number; data: RosterResponse | null; loading: boolean }> = [];
    const { result, rerender } = renderHook(
      ({ id }) => {
        const r = useRoster(id);
        renders.push({ id, data: r.data, loading: r.loading });
        return r;
      },
      { initialProps: { id: 10 } },
    );
    await waitFor(() => expect(result.current.data?.sessionId).toBe(10));

    rerender({ id: 11 });
    renders.length = 0;
    rerender({ id: 10 });

    expect(renders.length).toBeGreaterThan(0);
    expect(renders.every((r) => r.data === null && r.loading)).toBe(true);

    // 늦게 도착한 B 응답은 무시한다.
    await act(async () => {
      resolveB({ data: body(11) } as Res);
    });
    expect(result.current.data).toBeNull();
    expect(result.current.loading).toBe(true);

    await act(async () => {
      resolveA2({ data: body(10) } as Res);
    });
    expect(result.current.data?.sessionId).toBe(10);
    expect(result.current.loading).toBe(false);
  });

  it('reload는 같은 회차를 다시 조회한다', async () => {
    rosterMock.mockResolvedValue({ data: body(10) } as Res);
    const { result } = renderHook(() => useRoster(10));
    await waitFor(() => expect(result.current.loading).toBe(false));

    act(() => result.current.reload());
    expect(result.current.loading).toBe(true);
    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(rosterMock).toHaveBeenCalledTimes(2);
  });
});
