import { Alert, Box, Button, Stack, TextField, Typography } from '@mui/material';
import { useState } from 'react';
import type { FormEvent } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { toApiError } from '../shared/apiError';
import { useAuth } from './useAuth';

function resolveFrom(state: unknown): string {
  const from = (state as { from?: unknown } | null)?.from;
  return typeof from === 'string' && from !== '' && from !== '/login' && !from.startsWith('/login?')
    ? from
    : '/courses';
}

/** 로그인 화면 (D-32, D-33). */
export function LoginPage() {
  const { login, user, expired } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const [employeeNo, setEmployeeNo] = useState('');
  const [password, setPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const from = resolveFrom(location.state);

  if (user) {
    return <Navigate to={from} replace />;
  }

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      await login(employeeNo.trim(), password);
      navigate(from, { replace: true });
    } catch (err) {
      const status = (err as { response?: { status?: number } } | null)?.response?.status;
      if (status === 401) {
        setError('사번 또는 비밀번호가 올바르지 않습니다.');
      } else {
        const apiError = toApiError(err);
        setError(apiError.message || '로그인 중 문제가 발생했습니다. 잠시 후 다시 시도해 주세요.');
      }
      setSubmitting(false);
    }
  };

  return (
    <Box component="form" onSubmit={handleSubmit} sx={{ maxWidth: 400, mx: 'auto', mt: 6 }}>
      <Stack spacing={2}>
        <Typography variant="h5" component="h1">
          로그인
        </Typography>
        {expired && <Alert severity="info">로그인이 만료되었습니다. 다시 로그인해 주세요.</Alert>}
        {error && <Alert severity="error">{error}</Alert>}
        <TextField
          label="사번"
          value={employeeNo}
          onChange={(e) => setEmployeeNo(e.target.value)}
          autoComplete="username"
          required
          autoFocus
        />
        <TextField
          label="비밀번호"
          type="password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          autoComplete="current-password"
          required
        />
        <Button type="submit" variant="contained" disabled={submitting}>
          로그인
        </Button>
      </Stack>
    </Box>
  );
}
