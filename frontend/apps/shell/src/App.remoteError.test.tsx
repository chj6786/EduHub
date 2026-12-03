import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import App from './App';
import { AuthProvider } from './auth/AuthContext';

// remote 모듈 로드가 실패하는 상황 (NFR-07, D-37). 가짜 모듈 팩토리가 던지면 import()가 거부된다.
vi.mock('courseMfe/CourseListPage', () => {
  throw new Error('remoteEntry 로드 실패');
});

describe('remote 로드 실패', () => {
  it('그 자리에 오류 안내를 보이고 상단 바는 남는다', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    render(
      <MemoryRouter initialEntries={['/courses']}>
        <AuthProvider>
          <App />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByText('화면을 불러오지 못했습니다. 페이지를 새로고침해 주세요.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: '교육과정' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: '로그인' })).toBeInTheDocument();
  });
});
