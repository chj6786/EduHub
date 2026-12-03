import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 3001,
    strictPort: true,
    // /api 요청을 백엔드로 넘긴다. 브라우저에는 같은 출처라 CORS 설정이 필요 없다.
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  // 빌드 결과를 3001에서 서빙할 때(E2E)도 같은 프록시를 쓴다.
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
});
