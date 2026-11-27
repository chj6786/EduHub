import { AppBar, Box, Button, Container, Toolbar, Typography } from '@mui/material';
import { useState } from 'react';
import { Link as RouterLink, Navigate, Route, Routes, useLocation, useNavigate, useParams } from 'react-router-dom';
import { useAuth } from './auth/useAuth';
import { LoginPage } from './auth/LoginPage';
import { RequireAuth } from './auth/RequireAuth';
import { EnrollButton, EnrollmentStatusProvider } from './enrollment/EnrollButton';
import MyEnrollmentsPage from './enrollment/MyEnrollmentsPage';
import RosterPage from './enrollment/RosterPage';
import CourseDetailPage from './pages/CourseDetailPage';
import CourseListPage from './pages/CourseListPage';
import AdminCoursePage from './pages/admin/AdminCoursePage';

// 화면 이동은 react-router가 맡는다 (D-31).

// 상단 바: 설계 UI-05 2절, UI-06. 메뉴는 로그인·역할에 따라 달라진다.
function NavButton({ to, active, children }: { to: string; active: boolean; children: string }) {
  return (
    <Button
      component={RouterLink}
      to={to}
      color="inherit"
      sx={{
        height: 64,
        borderRadius: 0,
        px: { xs: 1.25, sm: 2 },
        flexShrink: 0,
        whiteSpace: 'nowrap',
        color: active ? 'primary.main' : 'text.secondary',
        borderBottom: '3px solid',
        borderBottomColor: active ? 'primary.main' : 'transparent',
        '&:hover': { backgroundColor: 'transparent', color: 'primary.main' },
      }}
    >
      {children}
    </Button>
  );
}

function TopBar() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const { pathname } = useLocation();

  const handleLogout = () => {
    logout();
    navigate('/courses', { replace: true });
  };

  const displayName = user ? (user.name ?? user.employeeNo ?? '') : '';

  return (
    <AppBar position="static">
      <Toolbar sx={{ minHeight: 64, height: 64, px: { xs: 2, sm: 3 } }}>
        <Box
          component={RouterLink}
          to="/courses"
          sx={{
            display: 'flex',
            alignItems: 'center',
            gap: 1,
            color: 'text.primary',
            textDecoration: 'none',
            mr: { xs: 1, sm: 3 },
            flexShrink: 0,
          }}
        >
          <Box
            aria-hidden
            sx={{
              width: 32,
              height: 32,
              borderRadius: '8px',
              background: 'linear-gradient(135deg,#6366F1,#4F46E5)',
              color: '#fff',
              fontWeight: 800,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            E
          </Box>
          <Typography variant="h6" component="span" sx={{ fontWeight: 800, display: { xs: 'none', sm: 'inline' } }}>
            EduHub
          </Typography>
        </Box>
        {/* 좁은 화면에서는 메뉴가 줄바꿈되지 않고 가로로 스크롤된다. */}
        <Box
          component="nav"
          sx={{
            display: 'flex',
            minWidth: 0,
            overflowX: 'auto',
            scrollbarWidth: 'none',
            '&::-webkit-scrollbar': { display: 'none' },
          }}
        >
          <NavButton to="/courses" active={pathname.startsWith('/courses')}>
            교육과정
          </NavButton>
          {user && (
            <NavButton to="/my/enrollments" active={pathname.startsWith('/my')}>
              내 신청 내역
            </NavButton>
          )}
          {user?.role === 'ADMIN' && (
            <NavButton to="/admin" active={pathname.startsWith('/admin')}>
              과정 관리
            </NavButton>
          )}
        </Box>
        <Box sx={{ flex: 1 }} />
        {user ? (
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5, flexShrink: 0, ml: 1 }}>
            <Box sx={{ display: { xs: 'none', sm: 'block' }, textAlign: 'right' }}>
              <Typography variant="body2" sx={{ fontWeight: 700, lineHeight: 1.3 }}>
                {displayName}
              </Typography>
              <Typography variant="caption" color="text.secondary" component="div" sx={{ lineHeight: 1.3 }}>
                {`${user.employeeNo} · ${user.role === 'ADMIN' ? '관리자' : '사원'}`}
              </Typography>
            </Box>
            <Box
              aria-hidden
              sx={{
                width: 32,
                height: 32,
                borderRadius: '50%',
                bgcolor: 'primary.light',
                color: 'primary.main',
                fontWeight: 700,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              {displayName.charAt(0)}
            </Box>
            <Button
              color="inherit"
              onClick={handleLogout}
              sx={{ color: 'text.secondary', whiteSpace: 'nowrap', flexShrink: 0, minWidth: 'auto' }}
            >
              로그아웃
            </Button>
          </Box>
        ) : (
          <Button variant="contained" component={RouterLink} to="/login">
            로그인
          </Button>
        )}
      </Toolbar>
    </AppBar>
  );
}

function CourseListRoute() {
  const navigate = useNavigate();
  return <CourseListPage onSelectCourse={(id) => navigate(`/courses/${id}`)} />;
}

function CourseDetailRoute() {
  const { courseId } = useParams();
  const navigate = useNavigate();
  const location = useLocation();
  // 신청 뒤 상세(남은 자리)를 다시 불러오라는 신호.
  const [reloadKey, setReloadKey] = useState(0);
  const id = Number(courseId);
  if (!Number.isInteger(id) || id <= 0) return <NotFound />;
  // 앱 안에서 들어왔으면 이전 화면(검색 조건 포함)으로, 직접 열었으면 목록으로 간다.
  const handleBack = () => (location.key === 'default' ? navigate('/courses') : navigate(-1));
  // 신청 버튼은 enrollment/ 소관이라 슬롯으로 꽂는다. 내 신청 내역은 Provider가 한 번만 조회한다 (D-31).
  return (
    <EnrollmentStatusProvider onEnrolled={() => setReloadKey((k) => k + 1)}>
      <CourseDetailPage
        courseId={id}
        onBack={handleBack}
        reloadKey={reloadKey}
        renderSessionAction={(session, course) =>
          session.id === undefined ? null : (
            <EnrollButton
              sessionId={session.id}
              startDate={session.startDate ?? ''}
              sessionStatus={session.status ?? ''}
              courseStatus={course.status ?? ''}
            />
          )
        }
      />
    </EnrollmentStatusProvider>
  );
}

function NotFound() {
  return (
    <Container maxWidth="md" sx={{ py: 4 }}>
      <Typography variant="h5" component="h1" gutterBottom>
        페이지를 찾을 수 없습니다
      </Typography>
      <Button component={RouterLink} to="/courses">
        과정 목록으로
      </Button>
    </Container>
  );
}

export default function App() {
  return (
    <>
      <TopBar />
      <Container maxWidth={false} sx={{ maxWidth: 1100, mx: 'auto', py: 5, px: { xs: 2, sm: 3 } }}>
        <Routes>
          <Route path="/" element={<Navigate to="/courses" replace />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/courses" element={<CourseListRoute />} />
          <Route path="/courses/:courseId" element={<CourseDetailRoute />} />
          <Route
            path="/my/enrollments"
            element={
              <RequireAuth>
                <MyEnrollmentsPage />
              </RequireAuth>
            }
          />
          {/* D-34: 관리자 화면은 ADMIN만 (NFR-03) */}
          <Route
            path="/admin"
            element={
              <RequireAuth admin>
                <AdminCoursePage />
              </RequireAuth>
            }
          />
          {/* D-34: 회차 명단·수료 처리도 ADMIN만. 실제 차단은 서버의 401·403 */}
          <Route
            path="/admin/sessions/:sessionId/roster"
            element={
              <RequireAuth admin>
                <RosterPage />
              </RequireAuth>
            }
          />
          <Route path="*" element={<NotFound />} />
        </Routes>
      </Container>
    </>
  );
}
