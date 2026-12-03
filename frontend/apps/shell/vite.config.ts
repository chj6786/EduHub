import { federation } from '@module-federation/vite';
import react from '@vitejs/plugin-react';
import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vitest/config';

// shell은 Module Federation host다 (D-37, NFR-07). remote 주소는 개발에서는 각 개발 서버,
// `--mode deploy`(한 주소 배포, D-39)에서는 같은 출처의 /mfe/<앱>/ 이다.
export default defineConfig(({ mode }) => {
  const deploy = mode === 'deploy';
  const test = mode === 'test';
  return {
    plugins: [
      react(),
      // 단위 테스트(vitest)에서는 federation을 끄고 remote 이름을 가짜 파일로 바꾼다.
      ...(test
        ? []
        : [
            federation({
              name: 'shell',
              remotes: {
                courseMfe: {
                  type: 'module',
                  name: 'courseMfe',
                  entry: deploy ? '/mfe/course/remoteEntry.js' : 'http://localhost:3001/remoteEntry.js',
                },
                enrollmentMfe: {
                  type: 'module',
                  name: 'enrollmentMfe',
                  entry: deploy ? '/mfe/enrollment/remoteEntry.js' : 'http://localhost:3002/remoteEntry.js',
                },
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
    resolve: test
      ? {
          alias: [
            {
              find: /^(courseMfe|enrollmentMfe)\/(.+)$/,
              replacement: fileURLToPath(new URL('./src/test/remotes', import.meta.url)) + '/$1/$2.tsx',
            },
          ],
        }
      : undefined,
    build: { target: 'esnext' },
    server: {
      port: 3000,
      strictPort: true,
      // /api 요청을 백엔드로 넘긴다. 브라우저에는 같은 출처라 CORS 설정이 필요 없다.
      proxy: {
        '/api': 'http://localhost:8080',
      },
    },
    preview: {
      port: 3000,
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
  };
});
