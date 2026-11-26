import { createContext, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { authApi } from '../api/authApi';
import { UNAUTHORIZED_EVENT } from '../api/http';
import { TOKEN_STORAGE_KEY, tokenStore } from '../api/tokenStore';
import type { StoredUser } from '../api/tokenStore';

// 인증 상태 (D-32, D-33, D-34, NFR-03). Router 안에서 사용한다.
export type AuthStatus = 'checking' | 'authenticated' | 'anonymous';

export interface AuthUser {
  id?: number;
  employeeNo?: string;
  name?: string;
  role?: string;
}

export interface AuthContextValue {
  user: AuthUser | null;
  status: AuthStatus;
  /** 세션 만료로 로그아웃된 직후인지. 로그인 화면이 안내 문구를 보여 준다. */
  expired: boolean;
  login: (employeeNo: string, password: string) => Promise<void>;
  logout: () => void;
}

const MAX_TIMEOUT = 2147483647;

export const AuthContext = createContext<AuthContextValue | null>(null);

function toUser(u: StoredUser): AuthUser {
  return { id: u.id, employeeNo: u.employeeNo, name: u.name, role: u.role };
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const navigate = useNavigate();
  const location = useLocation();
  const [initial] = useState(() => tokenStore.get());
  const [user, setUser] = useState<AuthUser | null>(initial ? toUser(initial.user) : null);
  const [status, setStatus] = useState<AuthStatus>(initial ? 'checking' : 'anonymous');
  const [expired, setExpired] = useState(false);

  // 이벤트 핸들러가 항상 최신 위치를 보도록 ref에 둔다.
  const locationRef = useRef(location);
  locationRef.current = location;
  // 비동기 콜백이 최신 status를 동기적으로 확인하도록 ref에 둔다.
  const statusRef = useRef(status);
  statusRef.current = status;

  const logout = useCallback(() => {
    tokenStore.clear();
    setUser(null);
    setStatus('anonymous');
  }, []);

  const login = useCallback(async (employeeNo: string, password: string) => {
    const response = await authApi.login({
      loginRequest: { employeeNo, password },
    });
    const { accessToken, expiresIn, user: me } = response.data;
    if (!accessToken || !expiresIn || !me) {
      throw new Error('로그인 응답이 올바르지 않습니다.');
    }
    tokenStore.save({ accessToken, expiresIn, user: me });
    if (!tokenStore.get()) {
      // 저장소를 쓸 수 없으면 새로고침·API 호출에서 바로 로그아웃되므로 로그인을 성립시키지 않는다.
      tokenStore.clear();
      throw new Error('브라우저 저장소를 사용할 수 없어 로그인을 유지할 수 없습니다.');
    }
    setUser(toUser(me));
    setStatus('authenticated');
    setExpired(false);
  }, []);

  // 세션이 끝난 경우의 공통 처리: 로그아웃하고 로그인 화면으로 보낸다 (D-33).
  // clearStore=false는 다른 탭이 새로 저장한 세션을 지우지 않기 위함이다.
  const endSession = useCallback(
    (clearStore: boolean) => {
      if (clearStore) {
        tokenStore.clear();
      }
      statusRef.current = 'anonymous';
      setUser(null);
      setStatus('anonymous');
      setExpired(true);
      const { pathname, search } = locationRef.current;
      if (pathname === '/login') return;
      navigate('/login', { replace: true, state: { from: pathname + search } });
    },
    [navigate],
  );

  // 시작 시 저장된 토큰이 있으면 서버에 확인한다.
  useEffect(() => {
    if (!initial) return;
    let ignore = false;
    authApi
      .me()
      .then((response) => {
        if (ignore) return;
        setUser(toUser(response.data));
        setStatus('authenticated');
      })
      .catch((e: unknown) => {
        if (ignore) return;
        const code = (e as { response?: { status?: number } } | null)?.response?.status;
        if (code === 401) {
          // 401은 http 인터셉터가 UNAUTHORIZED_EVENT로 처리한다. 보낸 토큰과 저장된 토큰이 달라
          // 이벤트가 오지 않았다면(아직 checking) 여기서 종료 처리한다. 다른 탭의 새 세션은 지우지 않는다.
          if (statusRef.current === 'checking') endSession(false);
          return;
        }
        // 네트워크 오류·5xx 같은 일시 장애로는 로그아웃하지 않고 저장된 user로 계속 진행한다.
        setStatus('authenticated');
      });
    return () => {
      ignore = true;
    };
  }, [initial, endSession]);

  // 토큰을 실은 요청이 401이면 세션 종료.
  useEffect(() => {
    const onUnauthorized = () => endSession(true);
    window.addEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
  }, [endSession]);

  const signedIn = status !== 'anonymous';

  // 다른 탭에서 토큰이 지워지거나 다른 값으로 바뀐 경우(로그아웃·다른 계정 로그인).
  useEffect(() => {
    if (!signedIn) return;
    const onStorage = (e: StorageEvent) => {
      if (e.key === null || e.key === TOKEN_STORAGE_KEY) {
        endSession(e.newValue === null);
      }
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, [signedIn, endSession]);

  // 만료 시각이 되면 세션 종료. setTimeout 상한(약 24.8일)을 넘기지 않게 자른다.
  useEffect(() => {
    if (!signedIn) return;
    const expiresAt = tokenStore.getExpiresAt();
    if (expiresAt === null) return;
    let timer: ReturnType<typeof setTimeout>;
    const schedule = () => {
      const delay = Math.min(Math.max(expiresAt - Date.now(), 0), MAX_TIMEOUT);
      timer = setTimeout(() => {
        // 지연을 상한으로 잘랐다면 아직 만료 전이므로 다시 예약한다.
        if (Date.now() < expiresAt) {
          schedule();
        } else {
          endSession(true);
        }
      }, delay);
    };
    schedule();
    return () => clearTimeout(timer);
  }, [signedIn, user, endSession]);

  const value = useMemo(() => ({ user, status, expired, login, logout }), [user, status, expired, login, logout]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
