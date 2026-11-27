import { Box, Paper, SvgIcon, Typography } from '@mui/material';
import type { ReactNode } from 'react';

interface EmptyStateProps {
  icon?: ReactNode;
  title: string;
  description?: string;
}

// @mui/icons-material이 없어 기본 아이콘(받은 편지함 모양)은 SvgIcon으로 그린다.
function DefaultIcon() {
  return (
    <SvgIcon>
      <path d="M19 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V5a2 2 0 0 0-2-2zm0 12h-4a3 3 0 0 1-6 0H5V5h14v10z" />
    </SvgIcon>
  );
}

// UI-06: 빈 목록 안내. 흰 카드 가운데에 아이콘·제목·설명.
export function EmptyState({ icon, title, description }: EmptyStateProps) {
  return (
    <Paper sx={{ py: 8, px: 3, textAlign: 'center' }}>
      <Box
        sx={{
          width: 56,
          height: 56,
          mx: 'auto',
          mb: 2,
          borderRadius: '14px',
          bgcolor: 'primary.light',
          color: 'primary.main',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        {icon ?? <DefaultIcon />}
      </Box>
      <Typography variant="subtitle1" sx={{ fontWeight: 700 }}>
        {title}
      </Typography>
      {description && (
        <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
          {description}
        </Typography>
      )}
    </Paper>
  );
}
