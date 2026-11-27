import { Box, Typography } from '@mui/material';
import type { ReactNode } from 'react';

interface SectionHeaderProps {
  title: string;
  count?: number;
  actions?: ReactNode;
}

// UI-06: 섹션 제목. 예: "확정자 1"
export function SectionHeader({ title, count, actions }: SectionHeaderProps) {
  return (
    <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, mb: 1.5 }}>
      <Typography variant="h6" component="h2" sx={{ flex: 1 }}>
        {title}
        {count !== undefined && (
          <Box component="span" sx={{ color: 'primary.main', ml: 1 }}>
            {count}
          </Box>
        )}
      </Typography>
      {actions}
    </Box>
  );
}
