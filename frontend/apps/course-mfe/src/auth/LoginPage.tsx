import { Alert, Box, Button, Paper, Stack, TextField, Typography } from '@mui/material';
import { useState } from 'react';
import type { FormEvent } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { toApiError } from '../shared/apiError';
import { useAuth } from './useAuth';

const DEFAULT_FROM = '/courses';

// 로그인 후 이동 주소는 허용 목록 방식으로 거른다(오픈 리다이렉트 방지).
// 앱 내부 절대 경로('/'로 시작, '//'·'/\\' 아님, 제어 문자·공백 없음)만 받고, 로그인 화면 자신은 제외한다.
function resolveFrom(state: unknown): string {
  const from = (state as { from?: unknown } | null)?.from;
  if (typeof from !== 'string' || !from.startsWith('/')) return DEFAULT_FROM;
  if (from.startsWith('//') || from.startsWith('/\\')) return DEFAULT_FROM;
  // eslint-disable-next-line no-control-regex
  if (/[\u0000-\u0020\u007f]/.test(from)) return DEFAULT_FROM;
  const path = from.split(/[?#]/)[0];
  if (path === '/login' || path.startsWith('/login/')) return DEFAULT_FROM;
  return from;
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
    <Paper component="form" onSubmit={handleSubmit} sx={{ maxWidth: 400, mx: 'auto', mt: { xs: 2, sm: 8 }, p: 4 }}>
      <Stack spacing={2}>
        <Box sx={{ textAlign: 'center', mb: 1 }}>
          <Box
            aria-hidden
            sx={{
              width: 48,
              height: 48,
              mx: 'auto',
              mb: 2,
              borderRadius: '12px',
              background: 'linear-gradient(135deg,#6366F1,#4F46E5)',
              color: '#fff',
              fontWeight: 800,
              fontSize: 24,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            E
          </Box>
          <Typography variant="h5" component="h1">
            EduHub에 로그인
          </Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
            사번과 비밀번호를 입력하세요.
          </Typography>
        </Box>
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
        <Button type="submit" variant="contained" size="large" fullWidth disabled={submitting}>
          로그인
        </Button>
      </Stack>
    </Paper>
  );
}
