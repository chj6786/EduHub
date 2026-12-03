import React from 'react';
import ReactDOM from 'react-dom/client';
import { BrowserRouter, Route, Routes } from 'react-router-dom';
import MyEnrollmentsPage from './pages/MyEnrollmentsPage';
import RosterPage from './pages/RosterPage';

// 단독 실행용 진입점이다. 테마·인증·글꼴은 shell(host)이 맡으므로 여기서는 만들지 않는다 (D-37).
ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<MyEnrollmentsPage />} />
        <Route path="/admin/sessions/:sessionId/roster" element={<RosterPage />} />
      </Routes>
    </BrowserRouter>
  </React.StrictMode>,
);
