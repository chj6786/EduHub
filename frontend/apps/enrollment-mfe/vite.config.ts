import { federation } from '@module-federation/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

// enrollment-mfe는 Module Federation remote다 (D-37, NFR-07). shell이 가져다 쓴다.
// `--mode deploy`(한 주소 배포, D-39)에서는 /mfe/enrollment/ 아래에서 서비스된다.
export default defineConfig(({ mode }) => {
  const deploy = mode === 'deploy';
  const test = mode === 'test';
  return {
    base: deploy ? '/mfe/enrollment/' : '/',
    plugins: [
      react(),
      // 단위 테스트(vitest)에서는 federation을 끈다.
      ...(test
        ? []
        : [
            federation({
              name: 'enrollmentMfe',
              filename: 'remoteEntry.js',
              exposes: {
                './EnrollButton': './src/components/EnrollButton.tsx',
                './MyEnrollmentsPage': './src/pages/MyEnrollmentsPage.tsx',
                './RosterPage': './src/pages/RosterPage.tsx',
              },
              // shell과 똑같이 맞춘다. 다르면 shared 모듈이 둘로 갈라진다.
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
      port: 3002,
      strictPort: true,
      // remote 단독 실행에서도 /api 요청을 백엔드로 넘긴다.
      proxy: {
        '/api': 'http://localhost:8080',
      },
    },
    preview: {
      port: 3002,
      strictPort: true,
      proxy: {
        '/api': 'http://localhost:8080',
      },
    },
    test: {
      environment: 'jsdom',
      setupFiles: ['./src/test/setup.ts'],
      testTimeout: 15000,
    },
  };
});
