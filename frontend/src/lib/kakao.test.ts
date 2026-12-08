import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { clearSignupProgress, kakaoAuthorizeUrl, kakaoRedirectUri, loadSignupProgress, saveSignupProgress, SIGNUP_KEEP_MS } from './kakao'

describe('kakao', () => {
  it('Redirect URI 는 카카오 디벨로퍼스에 등록한 주소와 같아야 한다', () => {
    expect(kakaoRedirectUri('http://localhost:5173')).toBe('http://localhost:5173/auth/kakao/callback')
    expect(kakaoRedirectUri('https://anam3.onrender.com')).toBe('https://anam3.onrender.com/auth/kakao/callback')
  })

  it('카카오 로그인 창 주소', () => {
    const url = new URL(kakaoAuthorizeUrl('rest-key', 'https://anam3.onrender.com/auth/kakao/callback', 'abc'))
    expect(url.origin + url.pathname).toBe('https://kauth.kakao.com/oauth/authorize')
    expect(url.searchParams.get('client_id')).toBe('rest-key')
    expect(url.searchParams.get('redirect_uri')).toBe('https://anam3.onrender.com/auth/kakao/callback')
    expect(url.searchParams.get('response_type')).toBe('code')
    expect(url.searchParams.get('state')).toBe('abc')
  })
})

describe('가입 중인 진행 (앱이 닫혀도 이어서)', () => {
  const storage = () => {
    const store = new Map<string, string>()
    return {
      store,
      getItem: (k: string) => store.get(k) ?? null,
      setItem: (k: string, v: string) => void store.set(k, v),
      removeItem: (k: string) => void store.delete(k),
    }
  }
  let local: ReturnType<typeof storage>
  let session: ReturnType<typeof storage>
  beforeEach(() => {
    local = storage()
    session = storage()
    vi.stubGlobal('window', { localStorage: local, sessionStorage: session })
  })
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })
  const progress = { signupToken: 't1', email: null, schoolId: null, schoolName: null, via: 'email' as const }

  it('탭이 아니라 기기에 남긴다 (메일 앱에 다녀오는 사이 앱이 닫혀도)', () => {
    saveSignupProgress(progress)
    expect(local.store.has('anam3.signup')).toBe(true)
    expect(loadSignupProgress()?.signupToken).toBe('t1')
  })

  it('가입 토큰을 받은 지 오래되면 버린다', () => {
    vi.useFakeTimers()
    vi.setSystemTime(1_000_000)
    saveSignupProgress(progress)
    expect(loadSignupProgress(1_000_000 + SIGNUP_KEEP_MS)).not.toBeNull()
    expect(loadSignupProgress(1_000_000 + SIGNUP_KEEP_MS + 1)).toBeNull()
    expect(local.store.size).toBe(0)
  })

  it('예전 버전이 탭에 남긴 진행도 읽고, 지우면 둘 다 지운다', () => {
    session.setItem('anam3.signup', JSON.stringify(progress))
    expect(loadSignupProgress()?.signupToken).toBe('t1')
    clearSignupProgress()
    expect(session.store.size).toBe(0)
    expect(loadSignupProgress()).toBeNull()
  })
})
