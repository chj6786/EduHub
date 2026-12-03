import type { CourseDetailResponse } from '@eduhub/api-client';
import { act, renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { courseApi } from '../api/courseApi';
import { useCourseDetail } from './useCourseDetail';

vi.mock('../api/courseApi', () => ({
  courseApi: { detail: vi.fn() },
}));

const detailMock = vi.mocked(courseApi.detail);

const course: CourseDetailResponse = {
  id: 1,
  title: 'JPA 기초',
  category: '개발',
  description: 'JPA 입문 과정',
  status: 'OPEN',
  sessions: [{ id: 10, startDate: '2026-12-01', place: '본사 3층', capacity: 20, remainingSeats: 20, status: 'OPEN' }],
};

describe('useCourseDetail', () => {
  beforeEach(() => {
    detailMock.mockReset();
  });

  it('과정 상세를 불러온다', async () => {
    detailMock.mockResolvedValue({ data: course } as Awaited<ReturnType<typeof courseApi.detail>>);

    const { result } = renderHook(() => useCourseDetail(1));

    expect(result.current.loading).toBe(true);
    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.data).toEqual(course);
    expect(result.current.error).toBeNull();
    expect(result.current.notFound).toBe(false);
    expect(detailMock).toHaveBeenCalledWith({ id: 1 });
  });

  it('404면 notFound를 켠다', async () => {
    const error = Object.assign(new Error('Request failed with status code 404'), {
      response: { status: 404 },
    });
    detailMock.mockRejectedValue(error);

    const { result } = renderHook(() => useCourseDetail(999));
    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.notFound).toBe(true);
    expect(result.current.error).toBe(error);
    expect(result.current.data).toBeNull();
  });

  it('그 밖의 실패는 error만 채운다', async () => {
    detailMock.mockRejectedValue(new Error('Network Error'));

    const { result } = renderHook(() => useCourseDetail(1));
    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.error?.message).toBe('Network Error');
    expect(result.current.notFound).toBe(false);
    expect(result.current.data).toBeNull();
  });

  it('id가 바뀌면 다시 불러온다', async () => {
    detailMock.mockResolvedValue({ data: course } as Awaited<ReturnType<typeof courseApi.detail>>);

    const { result, rerender } = renderHook(({ id }) => useCourseDetail(id), {
      initialProps: { id: 1 },
    });
    await waitFor(() => expect(result.current.loading).toBe(false));

    rerender({ id: 2 });
    await waitFor(() => expect(detailMock).toHaveBeenLastCalledWith({ id: 2 }));
    await waitFor(() => expect(result.current.loading).toBe(false));
  });

  it('reloadKey가 바뀌면 data를 유지한 채 조용히 다시 불러온다', async () => {
    const updated = { ...course, sessions: [{ ...course.sessions![0], remainingSeats: 19 }] };
    detailMock.mockResolvedValueOnce({ data: course } as Awaited<ReturnType<typeof courseApi.detail>>);
    let resolveSecond!: (v: Awaited<ReturnType<typeof courseApi.detail>>) => void;
    detailMock.mockReturnValueOnce(new Promise((r) => (resolveSecond = r)));

    const { result, rerender } = renderHook(({ key }) => useCourseDetail(1, key), { initialProps: { key: 0 } });
    await waitFor(() => expect(result.current.loading).toBe(false));

    rerender({ key: 1 });
    expect(result.current.loading).toBe(false);
    expect(result.current.data).toEqual(course);
    expect(detailMock).toHaveBeenCalledTimes(2);

    await act(async () => {
      resolveSecond({ data: updated } as Awaited<ReturnType<typeof courseApi.detail>>);
    });
    expect(result.current.data).toEqual(updated);
  });

  it('조용한 다시 불러오기가 실패해도 이전 data와 화면 상태를 그대로 둔다', async () => {
    detailMock.mockResolvedValueOnce({ data: course } as Awaited<ReturnType<typeof courseApi.detail>>);
    detailMock.mockRejectedValueOnce(new Error('Network Error'));

    const { result, rerender } = renderHook(({ key }) => useCourseDetail(1, key), { initialProps: { key: 0 } });
    await waitFor(() => expect(result.current.loading).toBe(false));

    rerender({ key: 1 });
    await waitFor(() => expect(detailMock).toHaveBeenCalledTimes(2));
    await act(async () => {});

    expect(result.current.data).toEqual(course);
    expect(result.current.error).toBeNull();
  });

  it('A→B→A로 돌아온 뒤 A가 실패하면 조용한 재조회로 오해하지 않고 오류를 보여 준다', async () => {
    type R = Awaited<ReturnType<typeof courseApi.detail>>;
    detailMock.mockResolvedValueOnce({ data: course } as R);
    detailMock.mockReturnValueOnce(new Promise<R>(() => {}));
    detailMock.mockRejectedValueOnce(
      Object.assign(new Error('Request failed with status code 404'), { response: { status: 404 } }),
    );

    const { result, rerender } = renderHook(({ id }) => useCourseDetail(id), { initialProps: { id: 1 } });
    await waitFor(() => expect(result.current.loading).toBe(false));

    rerender({ id: 2 });
    rerender({ id: 1 });
    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.error).not.toBeNull();
    expect(result.current.notFound).toBe(true);
    expect(result.current.data).toBeNull();
  });

  it('조용한 재조회 도중 과정이 바뀌면 늦게 도착한 응답을 무시한다', async () => {
    type R = Awaited<ReturnType<typeof courseApi.detail>>;
    const other = { ...course, id: 2, title: '다른 과정' };
    let resolveReload!: (v: R) => void;
    detailMock.mockResolvedValueOnce({ data: course } as R);
    detailMock.mockReturnValueOnce(new Promise<R>((r) => (resolveReload = r)));
    detailMock.mockResolvedValueOnce({ data: other } as R);

    const { result, rerender } = renderHook(({ id, key }) => useCourseDetail(id, key), {
      initialProps: { id: 1, key: 0 },
    });
    await waitFor(() => expect(result.current.loading).toBe(false));

    rerender({ id: 1, key: 1 });
    rerender({ id: 2, key: 1 });
    await waitFor(() => expect(result.current.data).toEqual(other));

    await act(async () => {
      resolveReload({ data: { ...course, title: '늦은 응답' } } as R);
    });
    expect(result.current.data).toEqual(other);
  });
});
