import { AppBar, Box, Button, Container, Toolbar, Typography } from '@mui/material';
import { Link as RouterLink, Navigate, Route, Routes, useLocation, useNavigate, useParams } from 'react-router-dom';
import { useAuth } from './auth/useAuth';
import { LoginPage } from './auth/LoginPage';
import { RequireAuth } from './auth/RequireAuth';
import CourseDetailPage from './pages/CourseDetailPage';
import CourseListPage from './pages/CourseListPage';
import AdminCoursePage from './pages/admin/AdminCoursePage';

// 화면 이동은 react-router가 맡는다 (D-31).

// 상단 바: 설계 UI-05 2절. 메뉴는 로그인·역할에 따라 달라진다.
function TopBar() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();

  const handleLogout = () => {
    logout();
    navigate('/courses', { replace: true });
  };

  return (
    <AppBar position="static">
      <Toolbar>
        <Typography
          variant="h6"
          component={RouterLink}
          to="/courses"
          sx={{ color: 'inherit', textDecoration: 'none', mr: 2 }}
        >
          EduHub
        </Typography>
        <Button color="inherit" component={RouterLink} to="/courses">
          과정 목록
        </Button>
        {user && (
          <Button color="inherit" component={RouterLink} to="/my/enrollments">
            내 신청 내역
          </Button>
        )}
        {user?.role === 'ADMIN' && (
          <Button color="inherit" component={RouterLink} to="/admin">
            과정 관리
          </Button>
        )}
        <Box sx={{ flex: 1 }} />
        {user ? (
          <>
            <Typography variant="body2" sx={{ mr: 1 }}>
              {user.name ?? user.employeeNo}
            </Typography>
            <Button color="inherit" onClick={handleLogout}>
              로그아웃
            </Button>
          </>
        ) : (
          <Button color="inherit" component={RouterLink} to="/login">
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
  const id = Number(courseId);
  if (!Number.isInteger(id) || id <= 0) return <NotFound />;
  // 앱 안에서 들어왔으면 이전 화면(검색 조건 포함)으로, 직접 열었으면 목록으로 간다.
  const handleBack = () => (location.key === 'default' ? navigate('/courses') : navigate(-1));
  return <CourseDetailPage courseId={id} onBack={handleBack} />;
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
      <Routes>
        <Route path="/" element={<Navigate to="/courses" replace />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/courses" element={<CourseListRoute />} />
        <Route path="/courses/:courseId" element={<CourseDetailRoute />} />
        <Route
          path="/my/enrollments"
          element={
            <RequireAuth>
              {/* T6에서 MyEnrollmentsPage로 교체 */}
              <Container maxWidth="md" sx={{ py: 4 }}>
                <Typography>준비 중</Typography>
              </Container>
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
        <Route path="*" element={<NotFound />} />
      </Routes>
    </>
  );
}
