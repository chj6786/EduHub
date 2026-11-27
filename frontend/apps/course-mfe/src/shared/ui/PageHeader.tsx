import { Box, Link, Typography } from '@mui/material';
import type { ReactNode } from 'react';
import { Link as RouterLink } from 'react-router-dom';

interface PageHeaderProps {
  backTo?: { to: string; label: string };
  overline?: string;
  title: ReactNode;
  subtitle?: ReactNode;
  actions?: ReactNode;
}

// UI-06: 화면 맨 위 머리말. 뒤로 가기·오버라인·제목·부제와 오른쪽 액션.
export function PageHeader({ backTo, overline, title, subtitle, actions }: PageHeaderProps) {
  return (
    <Box sx={{ mb: 3 }}>
      {backTo && (
        <Link
          component={RouterLink}
          to={backTo.to}
          underline="hover"
          variant="body2"
          sx={{ color: 'text.secondary', display: 'inline-block', mb: 1.5 }}
        >
          {`← ${backTo.label}`}
        </Link>
      )}
      <Box sx={{ display: 'flex', flexDirection: { xs: 'column', sm: 'row' }, alignItems: { sm: 'flex-end' }, gap: 2 }}>
        <Box sx={{ flex: 1, minWidth: 0 }}>
          {overline && (
            <Typography variant="overline" component="div">
              {overline}
            </Typography>
          )}
          <Typography variant="h4" component="h1">
            {title}
          </Typography>
          {subtitle && (
            <Typography variant="body1" color="text.secondary" component="div" sx={{ mt: 0.5 }}>
              {subtitle}
            </Typography>
          )}
        </Box>
        {actions && <Box sx={{ display: 'flex', gap: 1, flexShrink: 0 }}>{actions}</Box>}
      </Box>
    </Box>
  );
}
