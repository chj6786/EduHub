import { beforeEach, describe, expect, it } from 'vitest';
import { SESSION_EVENT, tokenStore } from './tokenStore';

const user = { id: 1, employeeNo: 'E001', name: '홍길동', role: 'USER' };

describe('tokenStore', () => {
  beforeEach(() => localStorage.clear());

  it('저장한 세션을 그대로 돌려준다', () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user }, 1000);
    expect(tokenStore.get(2000)).toEqual({ accessToken: 'tok', user });
  });

  it('만료 시각이 지나면 null이고 저장값을 지운다', () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user }, 1000);
    expect(tokenStore.get(1000 + 60_000)).toBeNull();
    expect(localStorage.getItem('eduhub.accessToken')).toBeNull();
    expect(localStorage.getItem('eduhub.user')).toBeNull();
  });

  it('손상된 JSON이면 null이고 지운다', () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user }, 1000);
    localStorage.setItem('eduhub.user', '{broken');
    expect(tokenStore.get(2000)).toBeNull();
    expect(localStorage.getItem('eduhub.accessToken')).toBeNull();
  });

  it('clear는 모두 지운다', () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user }, 1000);
    tokenStore.clear();
    expect(tokenStore.get(2000)).toBeNull();
    expect(localStorage.length).toBe(0);
  });

  it('토큰만 남은 경우(일부 키 누락)는 null이고 지운다', () => {
    localStorage.setItem('eduhub.accessToken', 'tok');
    expect(tokenStore.get(2000)).toBeNull();
    expect(localStorage.getItem('eduhub.accessToken')).toBeNull();
  });

  it('expiresAt이 숫자가 아니면 null이고 지운다', () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user }, 1000);
    localStorage.setItem('eduhub.expiresAt', 'abc');
    expect(tokenStore.get(2000)).toBeNull();
    expect(localStorage.getItem('eduhub.user')).toBeNull();
  });

  it('user에서 id, employeeNo, name, role만 저장한다', () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user: { ...user, extra: 'x' } as typeof user }, 1000);
    expect(tokenStore.get(2000)?.user).toEqual(user);
  });
});

describe('tokenStore 세션 이벤트 (D-38)', () => {
  beforeEach(() => localStorage.clear());

  it('save와 clear는 eduhub:session 이벤트를 보낸다', () => {
    let count = 0;
    const listener = () => {
      count += 1;
    };
    window.addEventListener(SESSION_EVENT, listener);
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user });
    expect(count).toBe(1);
    tokenStore.clear();
    expect(count).toBe(2);
    window.removeEventListener(SESSION_EVENT, listener);
  });

  it('peek는 만료 토큰에 null을 주되 저장소를 지우지 않고 이벤트도 보내지 않는다', () => {
    tokenStore.save({ accessToken: 'tok', expiresIn: 60, user }, 1000);
    let count = 0;
    const listener = () => {
      count += 1;
    };
    window.addEventListener(SESSION_EVENT, listener);
    expect(tokenStore.peek(1000 + 60_000)).toBeNull();
    window.removeEventListener(SESSION_EVENT, listener);
    expect(count).toBe(0);
    expect(localStorage.getItem('eduhub.accessToken')).toBe('tok');
  });
});
