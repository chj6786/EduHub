import { Box, Link, SvgIcon, Typography } from '@mui/material';
import type { ReactNode } from 'react';
import { Link as RouterLink } from 'react-router-dom';

interface PageHeaderProps {
  backTo?: { to: string; label: string };
  title: ReactNode;
  /** 상태 칩 등. h1 밖 형제로 그린다. */
  titleAddon?: ReactNode;
  meta?: Array<{ label: string; value: ReactNode }>;
  description?: ReactNode;
  actions?: ReactNode;
  /** @deprecated UI-07: 쓰지 않는다. 화면 정리(T3·T4) 전까지 호환용으로 무시한다. */
  overline?: string;
  /** @deprecated UI-07: description을 쓴다. 화면 정리 전까지 description이 없을 때만 대신 그린다. */
  subtitle?: ReactNode;
}

function ChevronLeft() {
  return (
    <SvgIcon aria-hidden sx={{ fontSize: 16, mr: 0.25 }} viewBox="0 0 24 24">
      <path d="M15.4 6.4 14 5l-7 7 7 7 1.4-1.4L9.8 12z" />
    </SvgIcon>
  );
}

// UI-07: 화면 맨 위 머리말. 뒤로 링크, 명조 제목, 메타 정의 목록, 설명, 오른쪽 액션.
export function PageHeader({ backTo, title, titleAddon, meta, description, actions, subtitle }: PageHeaderProps) {
  const desc = description ?? subtitle;
  return (
    <Box sx={{ mb: 4 }}>
      {backTo && (
        <Link
          component={RouterLink}
          to={backTo.to}
          underline="hover"
          variant="body2"
          sx={{ color: 'text.secondary', display: 'inline-flex', alignItems: 'center', mb: 1.5 }}
        >
          <ChevronLeft />
          {backTo.label}
        </Link>
      )}
      <Box sx={{ display: 'flex', flexDirection: { xs: 'column', sm: 'row' }, alignItems: { sm: 'flex-end' }, gap: 2 }}>
        <Box sx={{ flex: 1, minWidth: 0 }}>
          <Box sx={{ display: 'flex', alignItems: 'center', flexWrap: 'wrap', columnGap: 1.5, rowGap: 0.5 }}>
            <Typography variant="h4" component="h1">
              {title}
            </Typography>
            {titleAddon}
          </Box>
          {meta && meta.length > 0 && (
            <Box component="dl" sx={{ display: 'flex', flexWrap: 'wrap', columnGap: 4, rowGap: 1.5, m: 0, mt: 2 }}>
              {meta.map((item) => (
                <Box key={item.label}>
                  <Typography component="dt" variant="body2" color="text.secondary">
                    {item.label}
                  </Typography>
                  <Typography component="dd" variant="body1" sx={{ m: 0, fontWeight: 600 }}>
                    {item.value}
                  </Typography>
                </Box>
              ))}
            </Box>
          )}
          {desc && (
            <Typography variant="body1" color="text.secondary" component="div" sx={{ mt: 1.5 }}>
              {desc}
            </Typography>
          )}
        </Box>
        {actions && <Box sx={{ display: 'flex', gap: 1, flexShrink: 0 }}>{actions}</Box>}
      </Box>
    </Box>
  );
}
