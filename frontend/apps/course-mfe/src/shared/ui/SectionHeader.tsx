import { Box, Typography } from '@mui/material';
import type { ReactNode } from 'react';

interface SectionHeaderProps {
  title: string;
  count?: number;
  actions?: ReactNode;
}

// UI-07: 구역 제목. 제목 옆 숫자는 조용하게, 아래에 잉크색 1px 선.
export function SectionHeader({ title, count, actions }: SectionHeaderProps) {
  return (
    <Box
      sx={{
        display: 'flex',
        alignItems: 'center',
        gap: 1,
        pb: 1,
        mb: 2,
        borderBottom: '1px solid',
        borderBottomColor: 'text.primary',
      }}
    >
      <Typography variant="h6" component="h2" sx={{ flex: 1 }}>
        {title}
        {count !== undefined && (
          <Box component="span" sx={{ color: 'text.secondary', fontWeight: 400, ml: 1 }}>
            {count}
          </Box>
        )}
      </Typography>
      {actions}
    </Box>
  );
}
