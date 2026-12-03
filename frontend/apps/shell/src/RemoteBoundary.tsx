import { Alert, Box, CircularProgress } from '@mui/material';
import { Component, Suspense } from 'react';
import type { ReactNode } from 'react';
import { useLocation } from 'react-router-dom';

// remote 로드 실패가 shell 전체(상단 바)를 죽이지 않도록 그 자리만 오류 안내로 바꾼다 (NFR-07, D-37).
class RemoteBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  componentDidCatch(error: unknown) {
    console.error('remote 화면을 불러오지 못했습니다.', error);
  }

  render() {
    if (this.state.failed) {
      return <Alert severity="error">화면을 불러오지 못했습니다. 페이지를 새로고침해 주세요.</Alert>;
    }
    return this.props.children;
  }
}

/** remote 화면 하나를 감싼다. 경로가 바뀌면 key로 오류 상태를 푼다. */
export function Remote({ children }: { children: ReactNode }) {
  const { pathname } = useLocation();
  return (
    <RemoteBoundary key={pathname}>
      <Suspense
        fallback={
          <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
            <CircularProgress aria-label="불러오는 중" />
          </Box>
        }
      >
        {children}
      </Suspense>
    </RemoteBoundary>
  );
}
