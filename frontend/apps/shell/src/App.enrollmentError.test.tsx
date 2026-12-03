import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import App from './App';
import { AuthProvider } from './auth/AuthContext';

// enrollment-mfe만 로드에 실패하는 상황 (NFR-07). 상세(course-mfe)는 보이고 신청 버튼 자리에만 안내가 나온다.
vi.mock('enrollmentMfe/EnrollButton', () => {
  throw new Error('remoteEntry 로드 실패');
});
vi.mock('courseMfe/CourseDetailPage', () => ({
  default: (props: { renderSessionAction: (s: { id: number }, c: { status: string }) => unknown }) => (
    <div>
      가짜 과정 상세
      {props.renderSessionAction({ id: 1 }, { status: 'OPEN' }) as never}
    </div>
  ),
}));

describe('enrollment-mfe 로드 실패', () => {
  it('상세는 그대로 보이고 신청 버튼 자리에만 안내를 보인다', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    render(
      <MemoryRouter initialEntries={['/courses/1']}>
        <AuthProvider>
          <App />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByText(/가짜 과정 상세/)).toBeInTheDocument();
    expect(screen.getByText('신청 기능을 불러오지 못했습니다')).toBeInTheDocument();
    expect(screen.queryByText(/화면을 불러오지 못했습니다/)).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: '교육과정' })).toBeInTheDocument();
  });
});
