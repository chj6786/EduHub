import { Paper, Typography } from '@mui/material';
import type { ReactNode } from 'react';

interface EmptyStateProps {
  /** @deprecated UI-07: 아이콘 상자를 없앴다. 호환을 위해 받기만 하고 그리지 않는다. */
  icon?: ReactNode;
  title: string;
  description?: ReactNode;
  action?: ReactNode;
}

// UI-07: 빈 목록 안내. 흰 면 안에 왼쪽 정렬로 명조 제목, 회색 설명, 행동 버튼.
export function EmptyState({ title, description, action }: EmptyStateProps) {
  return (
    <Paper sx={{ py: 5, px: 4, textAlign: 'left' }}>
      <Typography variant="h5" component="p">
        {title}
      </Typography>
      {description && (
        <Typography variant="body1" color="text.secondary" component="div" sx={{ mt: 1 }}>
          {description}
        </Typography>
      )}
      {action && <div style={{ marginTop: 20 }}>{action}</div>}
    </Paper>
  );
}
