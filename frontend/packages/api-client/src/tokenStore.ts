// 로그인 토큰 저장소 (NFR-03, D-32). localStorage 접근 실패(사용 불가 환경)는 모두 "토큰 없음"으로 처리한다.
const TOKEN_KEY = 'eduhub.accessToken';
/** 다른 탭의 로그인·로그아웃을 storage 이벤트로 감지할 때 쓰는 키. */
export const TOKEN_STORAGE_KEY = TOKEN_KEY;
const EXPIRES_KEY = 'eduhub.expiresAt';
const USER_KEY = 'eduhub.user';

/** 저장·삭제 때 window로 보내는 이벤트 이름. remote가 로그인 상태 변화를 알아챈다 (D-38). */
export const SESSION_EVENT = 'eduhub:session';

function notifySession(): void {
  // D-38: 이벤트를 못 보내도 저장·삭제 자체는 성공이어야 하므로 실패는 삼킨다.
  try {
    window.dispatchEvent(new CustomEvent(SESSION_EVENT));
  } catch {
    // 알림만 못 갈 뿐이다.
  }
}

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
  notifySession();
}

// 저장값을 읽어 검증한다. stale=true는 만료·손상이라 지워야 한다는 뜻이다(부작용 없음).
function parse(now: number): { session: StoredSession | null; stale: boolean } {
  try {
    const accessToken = localStorage.getItem(TOKEN_KEY);
    const expiresAtRaw = localStorage.getItem(EXPIRES_KEY);
    const userJson = localStorage.getItem(USER_KEY);
    if (accessToken === null && expiresAtRaw === null && userJson === null) {
      return { session: null, stale: false };
    }
    const expiresAt = Number(expiresAtRaw);
    if (!accessToken || !userJson || expiresAtRaw === null || !Number.isFinite(expiresAt) || expiresAt <= now) {
      return { session: null, stale: true };
    }
    const user = JSON.parse(userJson);
    if (user === null || typeof user !== 'object') {
      return { session: null, stale: true };
    }
    return { session: { accessToken, user }, stale: false };
  } catch {
    return { session: null, stale: true };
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
    notifySession();
  },

  /** 만료·손상된 저장값은 지우고(이벤트 발행) null을 돌려준다. 렌더 중에는 쓰지 말고 peek()를 쓴다. */
  get(now: number = Date.now()): StoredSession | null {
    const { session, stale } = parse(now);
    if (stale) removeAll();
    return session;
  },

  /** get()과 같은 검증을 하되 저장소를 지우지도 이벤트를 보내지도 않는다. 렌더 중 읽기용 (D-38). */
  peek(now: number = Date.now()): StoredSession | null {
    return parse(now).session;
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
