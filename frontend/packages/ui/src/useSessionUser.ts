import { SESSION_EVENT, TOKEN_STORAGE_KEY, tokenStore, type StoredUser } from '@eduhub/api-client';
import { useSyncExternalStore } from 'react';

// D-38: remote는 shell의 AuthContext 대신 tokenStore 변경을 구독해 로그인 사용자를 안다.
// 화면 표시용이다. 권한의 최종 판단은 서버의 401·403이 한다.
let cachedKey: string | null = null;
let cachedUser: StoredUser | null = null;

// getSnapshot은 렌더 중 불리므로 지우거나 이벤트를 보내는 get() 대신 peek()를 쓴다.
// getSnapshot은 값이 같으면 같은 참조를 돌려줘야 무한 렌더가 나지 않는다. 사용자 정보를 직렬화해 비교한다.
function getSnapshot(): StoredUser | null {
  const user = tokenStore.peek()?.user ?? null;
  const key = user === null ? null : JSON.stringify(user);
  if (key !== cachedKey) {
    cachedKey = key;
    cachedUser = user;
  }
  return cachedUser;
}

function subscribe(onChange: () => void): () => void {
  const onStorage = (e: StorageEvent) => {
    if (e.key === null || e.key === TOKEN_STORAGE_KEY) onChange();
  };
  window.addEventListener(SESSION_EVENT, onChange);
  window.addEventListener('storage', onStorage);
  return () => {
    window.removeEventListener(SESSION_EVENT, onChange);
    window.removeEventListener('storage', onStorage);
  };
}

export function useSessionUser(): StoredUser | null {
  return useSyncExternalStore(subscribe, getSnapshot, () => null);
}
