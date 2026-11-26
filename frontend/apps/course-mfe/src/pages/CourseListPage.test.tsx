import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation, useNavigate } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useCourses } from '../hooks/useCourses';
import CourseListPage from './CourseListPage';

vi.mock('../hooks/useCourses', () => ({
  useCourses: vi.fn(),
}));

const useCoursesMock = vi.mocked(useCourses);

function LocationProbe() {
  const loc = useLocation();
  const navigate = useNavigate();
  return (
    <div>
      <div data-testid="search">{loc.search}</div>
      <button onClick={() => navigate(-1)}>뒤로</button>
    </div>
  );
}

function renderPage(ui: React.ReactElement, url = '/courses') {
  return render(
    <MemoryRouter initialEntries={[url]}>
      {ui}
      <LocationProbe />
    </MemoryRouter>,
  );
}

describe('CourseListPage', () => {
  beforeEach(() => {
    useCoursesMock.mockReset();
  });

  it('과정 목록을 표로 보여준다', () => {
    useCoursesMock.mockReturnValue({
      data: {
        content: [
          { id: 1, title: 'JPA 기초', category: '개발', status: 'OPEN' },
          { id: 2, title: '리더십 101', category: '리더십', status: 'CLOSED' },
        ],
        page: 0,
        size: 20,
        totalElements: 2,
      },
      loading: false,
      error: null,
    });

    renderPage(<CourseListPage />);

    expect(screen.getByRole('cell', { name: 'JPA 기초' })).toBeInTheDocument();
    expect(screen.getByRole('cell', { name: '개발' })).toBeInTheDocument();
    expect(screen.getByRole('cell', { name: '리더십 101' })).toBeInTheDocument();
    expect(screen.getByText('운영중')).toBeInTheDocument();
    expect(screen.getByText('종료')).toBeInTheDocument();
    // 첫 화면은 0페이지, 20건씩 조회한다.
    expect(useCoursesMock).toHaveBeenCalledWith({ keyword: '', category: '', page: 0, size: 20 });
  });

  it('불러오지 못하면 에러 메시지를 보여준다', () => {
    useCoursesMock.mockReturnValue({
      data: null,
      loading: false,
      error: new Error('Network Error'),
    });

    renderPage(<CourseListPage />);

    expect(screen.getByRole('alert')).toHaveTextContent('과정 목록을 불러오지 못했습니다. (Network Error)');
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('행을 클릭하면 과정 id를 넘긴다', async () => {
    useCoursesMock.mockReturnValue({
      data: {
        content: [{ id: 7, title: 'JPA 기초', category: '개발', status: 'OPEN' }],
        page: 0,
        size: 20,
        totalElements: 1,
      },
      loading: false,
      error: null,
    });
    const onSelectCourse = vi.fn();

    renderPage(<CourseListPage onSelectCourse={onSelectCourse} />);
    await userEvent.click(screen.getByRole('cell', { name: 'JPA 기초' }));

    expect(onSelectCourse).toHaveBeenCalledWith(7);
  });

  it('불러오는 중에는 로딩 표시를 보여준다', () => {
    useCoursesMock.mockReturnValue({ data: null, loading: true, error: null });

    renderPage(<CourseListPage />);

    expect(screen.getByRole('progressbar')).toBeInTheDocument();
  });

  it('URL 쿼리의 검색 조건으로 조회한다', () => {
    useCoursesMock.mockReturnValue({ data: null, loading: true, error: null });

    renderPage(<CourseListPage />, '/courses?keyword=JPA&category=개발&page=2');

    expect(useCoursesMock).toHaveBeenCalledWith({ keyword: 'JPA', category: '개발', page: 2, size: 20 });
  });

  it('검색하면 검색어가 URL 쿼리에 반영되고 첫 페이지로 돌아간다', async () => {
    useCoursesMock.mockReturnValue({ data: null, loading: false, error: null });

    renderPage(<CourseListPage />, '/courses?page=3');
    await userEvent.type(screen.getByLabelText('과정명'), 'Spring');
    await userEvent.click(screen.getByRole('button', { name: '검색' }));

    expect(screen.getByTestId('search')).toHaveTextContent('?keyword=Spring');
    expect(screen.getByTestId('search')).not.toHaveTextContent('page=');
  });

  it('뒤로 가면 입력칸이 URL의 검색어를 따라간다', async () => {
    useCoursesMock.mockReturnValue({ data: null, loading: false, error: null });

    renderPage(<CourseListPage />, '/courses?keyword=a');
    const input = screen.getByLabelText('과정명');
    expect(input).toHaveValue('a');
    await userEvent.clear(input);
    await userEvent.type(input, 'b');
    await userEvent.click(screen.getByRole('button', { name: '검색' }));
    expect(screen.getByTestId('search')).toHaveTextContent('?keyword=b');

    await userEvent.click(screen.getByRole('button', { name: '뒤로' }));
    expect(screen.getByLabelText('과정명')).toHaveValue('a');
  });

  it('검색하면 모르는 쿼리는 사라지고 분류는 남는다', async () => {
    useCoursesMock.mockReturnValue({ data: null, loading: false, error: null });

    renderPage(<CourseListPage />, '/courses?foo=1&category=개발');
    await userEvent.type(screen.getByLabelText('과정명'), 'x');
    await userEvent.click(screen.getByRole('button', { name: '검색' }));

    const search = screen.getByTestId('search');
    expect(search).toHaveTextContent('keyword=x');
    expect(search).toHaveTextContent('category=');
    expect(search).not.toHaveTextContent('foo');
  });

  it('분류를 바꾸면 page가 초기화된다', async () => {
    useCoursesMock.mockReturnValue({ data: null, loading: false, error: null });

    renderPage(<CourseListPage />, '/courses?page=3');
    await userEvent.click(screen.getByRole('combobox', { name: '분류' }));
    await userEvent.click(screen.getByRole('option', { name: '개발' }));

    const search = screen.getByTestId('search');
    expect(search).toHaveTextContent('category=');
    expect(search).not.toHaveTextContent('page=');
  });

  const pagedData = {
    data: { content: [], page: 0, size: 10, totalElements: 100 },
    loading: false,
    error: null,
  };

  it('페이지 이동이 쿼리에 반영된다', async () => {
    useCoursesMock.mockReturnValue(pagedData);

    renderPage(<CourseListPage />);
    await userEvent.click(screen.getByRole('button', { name: /next page|다음/i }));

    expect(screen.getByTestId('search')).toHaveTextContent('?page=1');
  });

  it('페이지 크기를 바꾸면 size가 반영되고 기본값 20이면 생략된다', async () => {
    useCoursesMock.mockReturnValue(pagedData);

    renderPage(<CourseListPage />);
    await userEvent.click(screen.getByRole('combobox', { name: /페이지당/ }));
    await userEvent.click(screen.getByRole('option', { name: '50' }));
    expect(screen.getByTestId('search')).toHaveTextContent('size=50');

    await userEvent.click(screen.getByRole('combobox', { name: /페이지당/ }));
    await userEvent.click(screen.getByRole('option', { name: '20' }));
    expect(screen.getByTestId('search')).not.toHaveTextContent('size=');
  });
});
