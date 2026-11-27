import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { EmptyState } from './EmptyState';
import { PageHeader } from './PageHeader';
import { SectionHeader } from './SectionHeader';
import { StatusChip } from './StatusChip';

describe('shared/ui', () => {
  it('PageHeader는 제목과 뒤로 가기 링크를 그린다', () => {
    render(
      <MemoryRouter>
        <PageHeader title="JPA 기초" backTo={{ to: '/courses', label: '교육과정' }} />
      </MemoryRouter>,
    );
    expect(screen.getByRole('heading', { level: 1, name: 'JPA 기초' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: '← 교육과정' })).toHaveAttribute('href', '/courses');
  });

  it('SectionHeader는 제목과 숫자를 그린다', () => {
    render(<SectionHeader title="확정자" count={1} />);
    expect(screen.getByRole('heading', { level: 2 })).toHaveTextContent('확정자1');
    expect(screen.getByText('1')).toBeInTheDocument();
  });

  it('EmptyState는 문구를 그린다', () => {
    render(<EmptyState title="신청 내역이 없습니다." description="과정을 신청해 보세요." />);
    expect(screen.getByText('신청 내역이 없습니다.')).toBeInTheDocument();
    expect(screen.getByText('과정을 신청해 보세요.')).toBeInTheDocument();
  });

  it('StatusChip은 라벨을 그린다', () => {
    render(<StatusChip tone="success" label="확정" />);
    expect(screen.getByText('확정')).toBeInTheDocument();
  });
});
