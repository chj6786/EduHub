// 로그인 토큰 저장소 (NFR-03, D-32). localStorage 접근 실패(사용 불가 환경)는 모두 "토큰 없음"으로 처리한다.
const TOKEN_KEY = 'eduhub.accessToken';
/** 다른 탭의 로그인·로그아웃을 storage 이벤트로 감지할 때 쓰는 키. */
export const TOKEN_STORAGE_KEY = TOKEN_KEY;
const EXPIRES_KEY = 'eduhub.expiresAt';
const USER_KEY = 'eduhub.user';

export interface StoredUser {
  id?: number;
  employeeNo?: string;
  name?: string;
  role?: string;
}

export interface StoredSession {
  accessToken: string;
  user: StoredUser;
}

function removeAll(): void {
  try {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(EXPIRES_KEY);
    localStorage.removeItem(USER_KEY);
  } catch {
    // 저장소를 쓸 수 없으면 지울 것도 없다.
  }
}

export const tokenStore = {
  /** expiresIn은 초 단위. 만료 시각은 epoch ms로 저장한다. */
  save(session: { accessToken: string; expiresIn: number; user: StoredUser }, now: number = Date.now()): void {
    try {
      localStorage.setItem(TOKEN_KEY, session.accessToken);
      localStorage.setItem(EXPIRES_KEY, String(now + session.expiresIn * 1000));
      // 응답 객체를 통째로 넘겨도 필요한 필드만 저장한다.
      const { id, employeeNo, name, role } = session.user;
      localStorage.setItem(USER_KEY, JSON.stringify({ id, employeeNo, name, role }));
    } catch {
      // 저장 실패 시 로그인이 유지되지 않을 뿐이다.
    }
  },

  get(now: number = Date.now()): StoredSession | null {
    try {
      const accessToken = localStorage.getItem(TOKEN_KEY);
      const expiresAtRaw = localStorage.getItem(EXPIRES_KEY);
      const userJson = localStorage.getItem(USER_KEY);
      if (accessToken === null && expiresAtRaw === null && userJson === null) {
        return null;
      }
      const expiresAt = Number(expiresAtRaw);
      if (!accessToken || !userJson || expiresAtRaw === null || !Number.isFinite(expiresAt) || expiresAt <= now) {
        removeAll();
        return null;
      }
      const user = JSON.parse(userJson);
      if (user === null || typeof user !== 'object') {
        removeAll();
        return null;
      }
      return { accessToken, user };
    } catch {
      removeAll();
      return null;
    }
  },

  /** 저장된 만료 시각(epoch ms). 없거나 읽을 수 없으면 null. */
  getExpiresAt(): number | null {
    try {
      const raw = localStorage.getItem(EXPIRES_KEY);
      if (raw === null) return null;
      const value = Number(raw);
      return Number.isFinite(value) ? value : null;
    } catch {
      return null;
    }
  },

  clear(): void {
    removeAll();
  },
};
