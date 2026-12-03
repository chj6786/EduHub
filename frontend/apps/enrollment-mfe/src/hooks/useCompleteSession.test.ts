import type { CompletionResult } from '@eduhub/api-client';
import { act, renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { enrollmentAdminApi } from '@eduhub/api-client';
import { ApiError } from '@eduhub/ui';
import { useCompleteSession } from './useCompleteSession';

vi.mock('@eduhub/api-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@eduhub/api-client')>()),
  enrollmentAdminApi: { complete: vi.fn() },
}));

const completeMock = vi.mocked(enrollmentAdminApi.complete);
type Res = Awaited<ReturnType<typeof enrollmentAdminApi.complete>>;

describe('useCompleteSession', () => {
  beforeEach(() => {
    completeMock.mockReset();
  });

  it('sessionId와 completionRequest.employeeIds를 전달하고 결과를 그대로 돌려준다', async () => {
    const body: CompletionResult = { completed: [1, 2], failed: [{ employeeId: 3, reason: 'NOT_ENROLLED' }] };
    completeMock.mockResolvedValue({ data: body } as Res);
    const { result } = renderHook(() => useCompleteSession());

    let response: CompletionResult | undefined;
    await act(async () => {
      response = await result.current.complete(10, [1, 2, 3]);
    });

    expect(completeMock).toHaveBeenCalledWith({ sessionId: 10, completionRequest: { employeeIds: [1, 2, 3] } });
    expect(response).toBe(body);
    expect(result.current.pending).toBe(false);
    expect(result.current.error).toBeNull();
  });

  it('모든 실패 사유(NOT_ENROLLED, WAITING, ALREADY_COMPLETED)를 같은 참조로 그대로 돌려준다', async () => {
    const body: CompletionResult = {
      completed: [1],
      failed: [
        { employeeId: 2, reason: 'NOT_ENROLLED' },
        { employeeId: 3, reason: 'WAITING' },
        { employeeId: 4, reason: 'ALREADY_COMPLETED' },
      ],
    };
    completeMock.mockResolvedValue({ data: body } as Res);
    const { result } = renderHook(() => useCompleteSession());

    let response: CompletionResult | undefined;
    await act(async () => {
      response = await result.current.complete(10, [1, 2, 3, 4]);
    });

    expect(response).toBe(body);
    expect(response?.failed?.map((f) => f.reason)).toEqual(['NOT_ENROLLED', 'WAITING', 'ALREADY_COMPLETED']);
  });

  it('진행 중에는 pending이 true다', async () => {
    let resolve!: (v: Res) => void;
    completeMock.mockReturnValue(new Promise<Res>((r) => (resolve = r)));
    const { result } = renderHook(() => useCompleteSession());

    let promise!: Promise<CompletionResult>;
    act(() => {
      promise = result.current.complete(10, [1]);
    });
    expect(result.current.pending).toBe(true);

    await act(async () => {
      resolve({ data: { completed: [1], failed: [] as CompletionResult['failed'] } } as Res);
      await promise;
    });
    expect(result.current.pending).toBe(false);
  });

  it('403 FORBIDDEN을 ApiError로 바꾸고 code를 보존한다', async () => {
    completeMock.mockRejectedValue({
      response: { status: 403, data: { code: 'FORBIDDEN', message: '권한이 없습니다.' } },
    });
    const { result } = renderHook(() => useCompleteSession());

    let thrown: unknown;
    await act(async () => {
      await result.current.complete(10, [1]).catch((e) => (thrown = e));
    });

    expect(thrown).toBeInstanceOf(ApiError);
    expect((thrown as ApiError).code).toBe('FORBIDDEN');
    expect(result.current.error?.code).toBe('FORBIDDEN');
  });

  it('409 서버 message를 보존하고 reset으로 오류를 지운다', async () => {
    completeMock.mockRejectedValue({
      response: { status: 409, data: { code: 'SESSION_NOT_ENDED', message: '아직 종료되지 않은 회차입니다.' } },
    });
    const { result } = renderHook(() => useCompleteSession());

    await act(async () => {
      await result.current.complete(10, [1]).catch(() => undefined);
    });
    expect(result.current.error?.message).toBe('아직 종료되지 않은 회차입니다.');

    act(() => result.current.reset());
    expect(result.current.error).toBeNull();
  });

  it('늦게 끝난 이전 호출은 상태를 덮어쓰지 않는다', async () => {
    let rejectFirst!: (e: unknown) => void;
    completeMock.mockReturnValueOnce(new Promise<Res>((_, rej) => (rejectFirst = rej)));
    completeMock.mockResolvedValueOnce({ data: { completed: [1] } } as Res);
    const { result } = renderHook(() => useCompleteSession());

    let first!: Promise<CompletionResult>;
    act(() => {
      first = result.current.complete(10, [1]);
      first.catch(() => undefined);
    });
    await act(async () => {
      await result.current.complete(11, [1]);
    });
    await act(async () => {
      rejectFirst({ response: { data: { code: 'X', message: '늦은 오류' } } });
      await first.catch(() => undefined);
    });

    await waitFor(() => expect(result.current.pending).toBe(false));
    expect(result.current.error).toBeNull();
  });
});
