import { federation } from '@module-federation/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

// course-mfe는 Module Federation remote다 (D-37, NFR-07). 한 주소 배포(D-39)에서는 /mfe/course/ 아래에서 서빙된다.
export default defineConfig(({ mode }) => ({
  base: mode === 'deploy' ? '/mfe/course/' : '/',
  plugins: [
    react(),
    // 단위 테스트(vitest)에서는 federation을 끈다.
    ...(mode === 'test'
      ? []
      : [
          federation({
            name: 'courseMfe',
            filename: 'remoteEntry.js',
            exposes: {
              './CourseListPage': './src/pages/CourseListPage.tsx',
              './CourseDetailPage': './src/pages/CourseDetailPage.tsx',
              './AdminCoursePage': './src/pages/admin/AdminCoursePage.tsx',
            },
            shared: {
              react: { singleton: true, requiredVersion: '^18.0.0' },
              'react-dom': { singleton: true, requiredVersion: '^18.0.0' },
              'react-router-dom': { singleton: true },
              '@mui/material': { singleton: true },
              '@emotion/react': { singleton: true },
              '@eduhub/api-client': { singleton: true },
            },
            dts: false,
          }),
        ]),
  ],
  build: { target: 'esnext' },
  server: {
    port: 3001,
    strictPort: true,
    // /api 요청을 백엔드로 넘긴다. 브라우저에는 같은 출처라 CORS 설정이 필요 없다.
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  // 빌드 결과를 3001에서 서빙할 때도 같은 프록시를 쓴다.
  preview: {
    port: 3001,
    strictPort: true,
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    // user.type과 MUI Select를 쓰는 테스트가 병렬 실행에서 기본 5초를 넘길 때가 있다.
    testTimeout: 15000,
  },
}));
