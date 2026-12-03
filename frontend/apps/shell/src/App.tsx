import { AppBar, Box, Button, CircularProgress, Container, Toolbar, Typography } from '@mui/material';
import { createContext, lazy, useContext, useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import { Link as RouterLink, Navigate, Route, Routes, useLocation, useNavigate, useParams } from 'react-router-dom';
import { useAuth } from './auth/useAuth';
import { LoginPage } from './auth/LoginPage';
import { RequireAuth } from './auth/RequireAuth';
import { Remote } from './RemoteBoundary';

// 업무 화면은 remote에서 지연 로드한다 (NFR-07, D-37). shell에는 두지 않는다.
const CourseListPage = lazy(() => import('courseMfe/CourseListPage'));
const CourseDetailPage = lazy(() => import('courseMfe/CourseDetailPage'));
const AdminCoursePage = lazy(() => import('courseMfe/AdminCoursePage'));
const MyEnrollmentsPage = lazy(() => import('enrollmentMfe/MyEnrollmentsPage'));
const RosterPage = lazy(() => import('enrollmentMfe/RosterPage'));
type EnrollmentModule = typeof import('enrollmentMfe/EnrollButton');

// 화면 이동은 react-router가 맡는다 (D-31).

// 상단 바: 설계 UI-05 2절, UI-06. 메뉴는 로그인·역할에 따라 달라진다.
function NavButton({ to, active, children }: { to: string; active: boolean; children: string }) {
  return (
    <Button
      component={RouterLink}
      to={to}
      color="inherit"
      sx={{
        height: 32,
        borderRadius: 999,
        px: { xs: 1.5, sm: 2 },
        mx: 0.25,
        flexShrink: 0,
        whiteSpace: 'nowrap',
        color: active ? 'primary.main' : 'rgba(255,255,255,0.7)',
        bgcolor: active ? '#F2F4F3' : 'transparent',
        '&:hover': { bgcolor: active ? '#F2F4F3' : 'rgba(255,255,255,0.1)', color: active ? 'primary.main' : '#fff' },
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
    <AppBar
      position="static"
      sx={{ bgcolor: 'primary.main', color: '#fff', boxShadow: 'none', border: 'none', borderRadius: 0 }}
    >
      <Toolbar sx={{ minHeight: 56, height: 56, px: { xs: 2, sm: 3 } }}>
        <Box
          component={RouterLink}
          to="/courses"
          sx={{ color: '#fff', textDecoration: 'none', mr: { xs: 1.5, sm: 3 }, flexShrink: 0 }}
        >
          <Typography
            component="span"
            sx={{ fontFamily: '"Gowun Batang", serif', fontWeight: 700, fontSize: 20, color: '#fff' }}
          >
            EduHub
          </Typography>
        </Box>
        {/* 좁은 화면에서는 메뉴가 줄바꿈되지 않고 가로로 스크롤된다. */}
        <Box
          component="nav"
          sx={{
            display: 'flex',
            alignItems: 'center',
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
              <Typography variant="body2" sx={{ fontWeight: 600, lineHeight: 1.3, color: '#fff' }}>
                {displayName}
              </Typography>
              <Typography variant="caption" component="div" sx={{ lineHeight: 1.3, color: 'rgba(255,255,255,0.6)' }}>
                {`${user.employeeNo}, ${user.role === 'ADMIN' ? '관리자' : '사원'}`}
              </Typography>
            </Box>
            <Box
              aria-hidden
              sx={{
                width: 32,
                height: 32,
                borderRadius: '50%',
                border: '1px solid #fff',
                color: '#fff',
                fontWeight: 600,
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
              sx={{ color: 'rgba(255,255,255,0.7)', whiteSpace: 'nowrap', flexShrink: 0, minWidth: 'auto' }}
            >
              로그아웃
            </Button>
          </Box>
        ) : (
          <Button
            variant="outlined"
            component={RouterLink}
            to="/login"
            sx={{
              color: '#fff',
              borderColor: '#fff',
              '&:hover': { borderColor: '#fff', bgcolor: 'rgba(255,255,255,0.1)' },
            }}
          >
            로그인
          </Button>
        )}
      </Toolbar>
    </AppBar>
  );
}

function CourseListRoute() {
  const navigate = useNavigate();
  return (
    <Remote>
      <CourseListPage onSelectCourse={(id) => navigate(`/courses/${id}`)} />
    </Remote>
  );
}

// 신청 버튼 모듈(enrollment-mfe)은 한 번만 불러온다. 실패해도 상세(course-mfe)는 그대로 그린다 (NFR-07).
// 업무 로직은 없고 조립만 한다. 불러온 모듈은 슬롯이 context로 받아 쓴다.
const EnrollmentModuleContext = createContext<EnrollmentModule | null>(null);

function EnrollmentGate({ onEnrolled, children }: { onEnrolled: () => void; children: ReactNode }) {
  const [state, setState] = useState<{ status: 'loading' | 'failed' | 'ready'; mod?: EnrollmentModule }>({
    status: 'loading',
  });
  useEffect(() => {
    let cancelled = false;
    import('enrollmentMfe/EnrollButton').then(
      (mod) => !cancelled && setState({ status: 'ready', mod }),
      (error) => {
        console.error('신청 기능을 불러오지 못했습니다.', error);
        if (!cancelled) setState({ status: 'failed' });
      },
    );
    return () => {
      cancelled = true;
    };
  }, []);

  if (state.status === 'loading') {
    return (
      <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
        <CircularProgress aria-label="불러오는 중" />
      </Box>
    );
  }
  if (state.status === 'failed' || !state.mod) {
    return <EnrollmentModuleContext.Provider value={null}>{children}</EnrollmentModuleContext.Provider>;
  }
  const { EnrollmentStatusProvider } = state.mod;
  return (
    <EnrollmentModuleContext.Provider value={state.mod}>
      <EnrollmentStatusProvider onEnrolled={onEnrolled}>{children}</EnrollmentStatusProvider>
    </EnrollmentModuleContext.Provider>
  );
}

function SessionAction(props: { sessionId: number; startDate: string; sessionStatus: string; courseStatus: string }) {
  const mod = useContext(EnrollmentModuleContext);
  if (!mod) {
    return (
      <Typography variant="caption" color="text.secondary">
        신청 기능을 불러오지 못했습니다
      </Typography>
    );
  }
  const { EnrollButton } = mod;
  return <EnrollButton {...props} />;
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
    <Remote>
      <EnrollmentGate onEnrolled={() => setReloadKey((k) => k + 1)}>
        <CourseDetailPage
          courseId={id}
          onBack={handleBack}
          reloadKey={reloadKey}
          renderSessionAction={(session, course) =>
            session.id === undefined ? null : (
              <SessionAction
                sessionId={session.id}
                startDate={session.startDate ?? ''}
                sessionStatus={session.status ?? ''}
                courseStatus={course.status ?? ''}
              />
            )
          }
        />
      </EnrollmentGate>
    </Remote>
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
      <Container maxWidth={false} sx={{ maxWidth: 1040, mx: 'auto', py: { xs: 3, md: 6 }, px: { xs: 2, sm: 3 } }}>
        <Routes>
          <Route path="/" element={<Navigate to="/courses" replace />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/courses" element={<CourseListRoute />} />
          <Route path="/courses/:courseId" element={<CourseDetailRoute />} />
          <Route
            path="/my/enrollments"
            element={
              <RequireAuth>
                <Remote>
                  <MyEnrollmentsPage />
                </Remote>
              </RequireAuth>
            }
          />
          {/* D-34: 관리자 화면은 ADMIN만 (NFR-03) */}
          <Route
            path="/admin"
            element={
              <RequireAuth admin>
                <Remote>
                  <AdminCoursePage />
                </Remote>
              </RequireAuth>
            }
          />
          {/* D-34: 회차 명단·수료 처리도 ADMIN만. 실제 차단은 서버의 401·403 */}
          <Route
            path="/admin/sessions/:sessionId/roster"
            element={
              <RequireAuth admin>
                <Remote>
                  <RosterPage />
                </Remote>
              </RequireAuth>
            }
          />
          <Route path="*" element={<NotFound />} />
        </Routes>
      </Container>
    </>
  );
}
