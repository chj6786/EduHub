import type { EnrollmentResponse } from '@eduhub/api-client';
import { act, renderHook } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { enrollmentApi } from '@eduhub/api-client';
import { ApiError } from '@eduhub/ui';
import { useCancelEnrollment } from './useCancelEnrollment';

vi.mock('@eduhub/api-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@eduhub/api-client')>()),
  enrollmentApi: { cancel: vi.fn() },
}));

const cancelMock = vi.mocked(enrollmentApi.cancel);
type Res = Awaited<ReturnType<typeof enrollmentApi.cancel>>;

describe('useCancelEnrollment', () => {
  beforeEach(() => {
    cancelMock.mockReset();
  });

  it('enrollmentId를 그대로 전달하고 응답을 돌려준다', async () => {
    const body: EnrollmentResponse = { id: 5, status: 'CANCELLED' };
    cancelMock.mockResolvedValue({ data: body } as Res);
    const { result } = renderHook(() => useCancelEnrollment());

    let response: EnrollmentResponse | undefined;
    await act(async () => {
      response = await result.current.cancel(5);
    });

    expect(cancelMock).toHaveBeenCalledWith({ enrollmentId: 5 });
    expect(response).toEqual(body);
    expect(result.current.pending).toBe(false);
  });

  it('진행 중에는 pending이 true다', async () => {
    let resolve!: (v: Res) => void;
    cancelMock.mockReturnValue(new Promise<Res>((r) => (resolve = r)));
    const { result } = renderHook(() => useCancelEnrollment());

    let promise!: Promise<EnrollmentResponse>;
    act(() => {
      promise = result.current.cancel(5);
    });
    expect(result.current.pending).toBe(true);

    await act(async () => {
      resolve({ data: { id: 5 } } as Res);
      await promise;
    });
    expect(result.current.pending).toBe(false);
  });

  it('409 오류를 ApiError로 바꿔 message와 code를 보존한다', async () => {
    cancelMock.mockRejectedValue({
      response: {
        data: { code: 'ALREADY_CANCELLED', message: '이미 취소된 신청입니다.' },
      },
    });
    const { result } = renderHook(() => useCancelEnrollment());

    let thrown: unknown;
    await act(async () => {
      await result.current.cancel(5).catch((e) => (thrown = e));
    });

    expect(thrown).toBeInstanceOf(ApiError);
    expect((thrown as ApiError).message).toBe('이미 취소된 신청입니다.');
    expect((thrown as ApiError).code).toBe('ALREADY_CANCELLED');
    expect(result.current.error?.code).toBe('ALREADY_CANCELLED');
  });

  it('늦게 끝난 이전 호출은 상태를 덮어쓰지 않는다', async () => {
    let rejectFirst!: (e: unknown) => void;
    cancelMock.mockReturnValueOnce(new Promise<Res>((_, rej) => (rejectFirst = rej)));
    cancelMock.mockResolvedValueOnce({ data: { id: 6 } } as Res);
    const { result } = renderHook(() => useCancelEnrollment());

    let first!: Promise<EnrollmentResponse>;
    act(() => {
      first = result.current.cancel(5);
      first.catch(() => undefined);
    });
    await act(async () => {
      await result.current.cancel(6);
    });
    await act(async () => {
      rejectFirst({ response: { data: { code: 'X', message: '늦은 오류' } } });
      await first.catch(() => undefined);
    });

    expect(result.current.error).toBeNull();
    expect(result.current.pending).toBe(false);
  });

  it('네트워크 오류(response 없음)는 message가 있는 ApiError가 된다', async () => {
    cancelMock.mockRejectedValue(new Error('Network Error'));
    const { result } = renderHook(() => useCancelEnrollment());

    let thrown: unknown;
    await act(async () => {
      await result.current.cancel(5).catch((e) => (thrown = e));
    });

    expect(thrown).toBeInstanceOf(ApiError);
    expect((thrown as ApiError).message).toBe('Network Error');
  });

  it('401 응답의 code를 보존한다', async () => {
    cancelMock.mockRejectedValue({
      response: { status: 401, data: { code: 'UNAUTHORIZED', message: '인증이 필요합니다.' } },
    });
    const { result } = renderHook(() => useCancelEnrollment());

    await act(async () => {
      await result.current.cancel(5).catch(() => undefined);
    });

    expect(result.current.error?.code).toBe('UNAUTHORIZED');
  });

  it('첫 호출이 늦게 실패해도 두 번째 호출이 진행 중이면 pending이 true로 남고 error는 null이다', async () => {
    let rejectFirst!: (e: unknown) => void;
    let resolveSecond!: (v: Res) => void;
    cancelMock.mockReturnValueOnce(new Promise<Res>((_, rej) => (rejectFirst = rej)));
    cancelMock.mockReturnValueOnce(new Promise<Res>((r) => (resolveSecond = r)));
    const { result } = renderHook(() => useCancelEnrollment());

    let first!: Promise<unknown>;
    let second!: Promise<unknown>;
    act(() => {
      first = result.current.cancel(5);
      first.catch(() => undefined);
      second = result.current.cancel(6);
    });
    await act(async () => {
      rejectFirst({ response: { data: { code: 'X', message: '첫 호출 오류' } } });
      await first.catch(() => undefined);
    });

    expect(result.current.pending).toBe(true);
    expect(result.current.error).toBeNull();

    await act(async () => {
      resolveSecond({ data: { id: 2 } } as Res);
      await second;
    });
    expect(result.current.pending).toBe(false);
  });

  // 한계: React 18은 언마운트된 컴포넌트의 setState 경고를 내지 않는다. 이 테스트는 "오류·경고 없음"만 확인하며,
  // 언마운트 후 상태 갱신을 막는 가드 자체를 검증하지는 못한다.
  it('언마운트 뒤에 resolve·reject돼도 오류나 경고가 없다', async () => {
    const spy = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    let resolve!: (v: Res) => void;
    cancelMock.mockReturnValueOnce(new Promise<Res>((r) => (resolve = r)));
    const a = renderHook(() => useCancelEnrollment());
    let p1!: Promise<unknown>;
    act(() => {
      p1 = a.result.current.cancel(5);
    });
    a.unmount();
    await act(async () => {
      resolve({ data: { id: 1 } } as Res);
      await p1;
    });

    let reject!: (e: unknown) => void;
    cancelMock.mockReturnValueOnce(new Promise<Res>((_, rej) => (reject = rej)));
    const b = renderHook(() => useCancelEnrollment());
    let p2!: Promise<unknown>;
    act(() => {
      p2 = b.result.current.cancel(5);
      p2.catch(() => undefined);
    });
    b.unmount();
    await act(async () => {
      reject(new Error('late'));
      await p2.catch(() => undefined);
    });

    expect(spy).not.toHaveBeenCalled();
    spy.mockRestore();
  });
});
