import { createRoot } from 'react-dom/client';
import { BrowserRouter, Route, Routes, useNavigate, useParams } from 'react-router-dom';
import AdminCoursePage from './pages/admin/AdminCoursePage';
import CourseDetailPage from './pages/CourseDetailPage';
import CourseListPage from './pages/CourseListPage';

// 단독 실행용 개발 진입점. 테마·인증은 host(shell)의 몫이라 여기서는 만들지 않는다 (D-37).
function ListRoute() {
  const navigate = useNavigate();
  return <CourseListPage onSelectCourse={(id) => navigate(`/courses/${id}`)} />;
}

function DetailRoute() {
  const navigate = useNavigate();
  const { courseId } = useParams();
  return <CourseDetailPage courseId={Number(courseId)} onBack={() => navigate('/courses')} />;
}

createRoot(document.getElementById('root') as HTMLElement).render(
  <BrowserRouter>
    <Routes>
      <Route path="/" element={<ListRoute />} />
      <Route path="/courses" element={<ListRoute />} />
      <Route path="/courses/:courseId" element={<DetailRoute />} />
      <Route path="/admin" element={<AdminCoursePage />} />
    </Routes>
  </BrowserRouter>,
);
