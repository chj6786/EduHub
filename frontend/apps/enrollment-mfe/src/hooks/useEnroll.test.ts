import type { EnrollmentResponse } from '@eduhub/api-client';
import { act, renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { enrollmentApi } from '@eduhub/api-client';
import { ApiError } from '@eduhub/ui';
import { useEnroll } from './useEnroll';

vi.mock('@eduhub/api-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@eduhub/api-client')>()),
  enrollmentApi: { enroll: vi.fn() },
}));

const enrollMock = vi.mocked(enrollmentApi.enroll);
type Res = Awaited<ReturnType<typeof enrollmentApi.enroll>>;

describe('useEnroll', () => {
  beforeEach(() => {
    enrollMock.mockReset();
  });

  it('sessionId를 그대로 전달하고 응답을 돌려준다', async () => {
    const body: EnrollmentResponse = {
      id: 5,
      sessionId: 10,
      status: 'WAITING',
      waitingNumber: 2,
    };
    enrollMock.mockResolvedValue({ data: body } as Res);
    const { result } = renderHook(() => useEnroll());

    let response: EnrollmentResponse | undefined;
    await act(async () => {
      response = await result.current.enroll(10);
    });

    expect(enrollMock).toHaveBeenCalledWith({ sessionId: 10 });
    expect(response).toEqual(body);
    expect(result.current.pending).toBe(false);
    expect(result.current.error).toBeNull();
  });

  it('진행 중에는 pending이 true다', async () => {
    let resolve!: (v: Res) => void;
    enrollMock.mockReturnValue(new Promise<Res>((r) => (resolve = r)));
    const { result } = renderHook(() => useEnroll());

    let promise!: Promise<EnrollmentResponse>;
    act(() => {
      promise = result.current.enroll(10);
    });
    expect(result.current.pending).toBe(true);

    await act(async () => {
      resolve({ data: { id: 1, status: 'CONFIRMED' } } as Res);
      await promise;
    });
    expect(result.current.pending).toBe(false);
  });

  it('409 오류를 ApiError로 바꿔 message와 code를 보존한다', async () => {
    enrollMock.mockRejectedValue({
      response: {
        data: { code: 'ALREADY_ENROLLED', message: '이미 신청한 회차입니다.' },
      },
    });
    const { result } = renderHook(() => useEnroll());

    let thrown: unknown;
    await act(async () => {
      await result.current.enroll(10).catch((e) => (thrown = e));
    });

    expect(thrown).toBeInstanceOf(ApiError);
    expect((thrown as ApiError).message).toBe('이미 신청한 회차입니다.');
    expect((thrown as ApiError).code).toBe('ALREADY_ENROLLED');
    expect(result.current.error?.code).toBe('ALREADY_ENROLLED');
  });

  it('늦게 끝난 이전 호출은 상태를 덮어쓰지 않는다', async () => {
    let rejectFirst!: (e: unknown) => void;
    enrollMock.mockReturnValueOnce(new Promise<Res>((_, rej) => (rejectFirst = rej)));
    enrollMock.mockResolvedValueOnce({
      data: { id: 2, status: 'CONFIRMED' },
    } as Res);
    const { result } = renderHook(() => useEnroll());

    let first!: Promise<EnrollmentResponse>;
    act(() => {
      first = result.current.enroll(10);
      first.catch(() => undefined);
    });
    await act(async () => {
      await result.current.enroll(11);
    });
    await act(async () => {
      rejectFirst({ response: { data: { code: 'X', message: '늦은 오류' } } });
      await first.catch(() => undefined);
    });

    await waitFor(() => expect(result.current.pending).toBe(false));
    expect(result.current.error).toBeNull();
  });

  it('네트워크 오류(response 없음)는 message가 있는 ApiError가 된다', async () => {
    enrollMock.mockRejectedValue(new Error('Network Error'));
    const { result } = renderHook(() => useEnroll());

    let thrown: unknown;
    await act(async () => {
      await result.current.enroll(10).catch((e) => (thrown = e));
    });

    expect(thrown).toBeInstanceOf(ApiError);
    expect((thrown as ApiError).message).toBe('Network Error');
  });

  it('401 응답의 code를 보존한다', async () => {
    enrollMock.mockRejectedValue({
      response: { status: 401, data: { code: 'UNAUTHORIZED', message: '인증이 필요합니다.' } },
    });
    const { result } = renderHook(() => useEnroll());

    await act(async () => {
      await result.current.enroll(10).catch(() => undefined);
    });

    expect(result.current.error?.code).toBe('UNAUTHORIZED');
  });

  it('첫 호출이 늦게 실패해도 두 번째 호출이 진행 중이면 pending이 true로 남고 error는 null이다', async () => {
    let rejectFirst!: (e: unknown) => void;
    let resolveSecond!: (v: Res) => void;
    enrollMock.mockReturnValueOnce(new Promise<Res>((_, rej) => (rejectFirst = rej)));
    enrollMock.mockReturnValueOnce(new Promise<Res>((r) => (resolveSecond = r)));
    const { result } = renderHook(() => useEnroll());

    let first!: Promise<unknown>;
    let second!: Promise<unknown>;
    act(() => {
      first = result.current.enroll(10);
      first.catch(() => undefined);
      second = result.current.enroll(11);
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
    enrollMock.mockReturnValueOnce(new Promise<Res>((r) => (resolve = r)));
    const a = renderHook(() => useEnroll());
    let p1!: Promise<unknown>;
    act(() => {
      p1 = a.result.current.enroll(10);
    });
    a.unmount();
    await act(async () => {
      resolve({ data: { id: 1 } } as Res);
      await p1;
    });

    let reject!: (e: unknown) => void;
    enrollMock.mockReturnValueOnce(new Promise<Res>((_, rej) => (reject = rej)));
    const b = renderHook(() => useEnroll());
    let p2!: Promise<unknown>;
    act(() => {
      p2 = b.result.current.enroll(10);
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
