import { Alert, Box, CircularProgress } from '@mui/material';
import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { useAuth } from './useAuth';

interface RequireAuthProps {
  children: ReactNode;
  /** true면 관리자(ADMIN)만 볼 수 있다. */
  admin?: boolean;
}

/** 로그인이 필요한 화면을 감싼다 (D-32). */
export function RequireAuth({ children, admin }: RequireAuthProps) {
  const { user, status } = useAuth();
  const location = useLocation();

  if (status === 'checking') {
    return (
      <Box sx={{ display: 'flex', justifyContent: 'center', p: 4 }}>
        <CircularProgress />
      </Box>
    );
  }
  if (!user) {
    return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
  }
  if (admin && user.role !== 'ADMIN') {
    return <Alert severity="warning">관리자만 사용할 수 있는 화면입니다.</Alert>;
  }
  return <>{children}</>;
}
