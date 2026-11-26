import axios from 'axios';
import { tokenStore } from './tokenStore';

// 모든 생성 클라이언트가 공유하는 Axios 인스턴스 (NFR-03, NFR-04).
export const UNAUTHORIZED_EVENT = 'eduhub:unauthorized';

export const http = axios.create();

function resolveUrl(config: { url?: string; baseURL?: string } | undefined): URL | null {
  try {
    return new URL(config?.url ?? '', config?.baseURL ?? window.location.origin);
  } catch {
    return null;
  }
}

// 토큰은 같은 출처의 요청에만 붙인다. 다른 출처로 나가는 요청에 토큰이 새지 않게 한다 (D-33, NFR-03).
http.interceptors.request.use((config) => {
  const session = tokenStore.get();
  const url = resolveUrl(config);
  if (session && url && url.origin === window.location.origin) {
    config.headers.set('Authorization', `Bearer ${session.accessToken}`);
  }
  return config;
});

// D-33: 401 처리. 요청에 실린 토큰이 지금 저장된 토큰과 같을 때만 세션 종료로 본다.
// - 오래된 토큰의 늦은 401이 새 로그인 세션을 지우지 않는다.
// - 동시 401이 여러 개여도 첫 번째만 토큰을 지우고 이벤트를 보낸다(이후엔 저장 토큰이 없다).
// 로그인 요청의 401(자격 증명 오류)과 403은 건드리지 않는다.
http.interceptors.response.use(
  (response) => response,
  (error) => {
    const config = error?.config;
    if (error?.response?.status === 401 && resolveUrl(config)?.pathname !== '/api/auth/login') {
      const sent = String(config?.headers?.get?.('Authorization') ?? '');
      const sentToken = sent.startsWith('Bearer ') ? sent.slice('Bearer '.length) : '';
      const current = tokenStore.get()?.accessToken;
      if (sentToken && current && sentToken === current) {
        tokenStore.clear();
        window.dispatchEvent(new CustomEvent(UNAUTHORIZED_EVENT));
      }
    }
    return Promise.reject(error);
  },
);
