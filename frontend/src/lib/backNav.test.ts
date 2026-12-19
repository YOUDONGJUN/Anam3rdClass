import { describe, expect, it } from 'vitest'
import { androidBackAction, canSwipeBack, inAppDepth, isTabRoot, parentPath, type ScreenState } from './backNav'

const screen = (over: Partial<ScreenState> = {}): ScreenState => ({
  pathname: '/meetups/12',
  depth: 2,
  dialogOpen: false,
  guarded: false,
  ...over,
})

describe('앱 안에서 몇 번째 화면인지', () => {
  it('React Router 가 센 idx, 없거나 이상하면 0', () => {
    expect(inAppDepth({ idx: 3, key: 'a' })).toBe(3)
    expect(inAppDepth({ idx: 0 })).toBe(0)
    expect(inAppDepth(null)).toBe(0)
    expect(inAppDepth({})).toBe(0)
    expect(inAppDepth({ idx: '2' })).toBe(0)
  })
})

describe('탭 첫 화면', () => {
  it('하단 메뉴 탭 첫 화면과 로그인 전 첫 화면', () => {
    for (const p of ['/', '/my-meetups', '/memories', '/me', '/welcome']) expect(isTabRoot(p)).toBe(true)
    for (const p of ['/notices', '/ranking', '/notifications', '/places', '/recap', '/meetups/3', '/meetups/new']) {
      expect(isTabRoot(p)).toBe(false)
    }
  })
})

describe('앞 화면이 없을 때 갈 윗 화면', () => {
  it('3교시 안쪽 화면은 그 3교시로', () => {
    expect(parentPath('/meetups/7/chat', true)).toBe('/meetups/7')
    expect(parentPath('/meetups/7/edit', true)).toBe('/meetups/7')
    expect(parentPath('/meetups/7/checkin', true)).toBe('/meetups/7')
    expect(parentPath('/meetups/7', true)).toBe('/')
    expect(parentPath('/meetups/new', true)).toBe('/')
  })

  it('공지는 공지 목록, 공지 수정은 그 공지로', () => {
    expect(parentPath('/notices/4', true)).toBe('/notices')
    expect(parentPath('/notices/new', true)).toBe('/notices')
    expect(parentPath('/notices/4/edit', true)).toBe('/notices/4')
  })

  it('내 정보에서 들어가는 화면은 내 정보로', () => {
    expect(parentPath('/places', true)).toBe('/me')
    expect(parentPath('/recap', true)).toBe('/me')
    expect(parentPath('/password', true)).toBe('/me')
    expect(parentPath('/terms', true)).toBe('/me')
  })

  it('로그인 전에는 로그인 · 첫 화면으로', () => {
    expect(parentPath('/password', false)).toBe('/login/email')
    expect(parentPath('/login/email', false)).toBe('/welcome')
    expect(parentPath('/signup', false)).toBe('/welcome')
    expect(parentPath('/privacy', false)).toBe('/welcome')
    expect(parentPath('/somewhere', false)).toBe('/welcome')
    expect(parentPath('/somewhere', true)).toBe('/')
  })
})

describe('아이폰 밀어서 뒤로', () => {
  it('앞 화면이 있는 안쪽 화면이면 된다', () => {
    expect(canSwipeBack(screen())).toBe(true)
    expect(canSwipeBack(screen({ pathname: '/notices', depth: 1 }))).toBe(true)
  })

  it('앞 화면이 앱 안에 없으면 (공유 링크 · 카카오 로그인 뒤) 안 된다', () => {
    expect(canSwipeBack(screen({ depth: 0 }))).toBe(false)
  })

  it('탭 첫 화면에서는 안 된다', () => {
    expect(canSwipeBack(screen({ pathname: '/', depth: 4 }))).toBe(false)
    expect(canSwipeBack(screen({ pathname: '/me', depth: 4 }))).toBe(false)
    expect(canSwipeBack(screen({ pathname: '/welcome', depth: 1 }))).toBe(false)
  })

  it('창이 열려 있거나 쓰던 내용이 있으면 안 된다 (먼저 닫거나 물어야 한다)', () => {
    expect(canSwipeBack(screen({ dialogOpen: true }))).toBe(false)
    expect(canSwipeBack(screen({ pathname: '/meetups/new', guarded: true }))).toBe(false)
  })
})

describe('안드로이드 뒤로', () => {
  const back = (over: Partial<ScreenState & { signedIn: boolean; askedLeave: boolean }> = {}) =>
    androidBackAction({ ...screen(over), signedIn: true, ...over })

  it('창이 열려 있으면 창부터 닫는다', () => {
    expect(back({ dialogOpen: true, guarded: true })).toEqual({ kind: 'close-dialog' })
  })

  it('쓰던 내용이 있으면 묻고, 나간다면 이어서', () => {
    expect(back({ pathname: '/meetups/new', guarded: true })).toEqual({ kind: 'ask-leave' })
    expect(back({ pathname: '/meetups/new', guarded: true, askedLeave: true })).toEqual({ kind: 'history' })
  })

  it('3교시 · 로그인 전 첫 화면에서는 앱을 내린다', () => {
    expect(back({ pathname: '/', depth: 3 })).toEqual({ kind: 'minimize' })
    expect(back({ pathname: '/welcome', signedIn: false })).toEqual({ kind: 'minimize' })
  })

  it('다른 탭 첫 화면에서는 3교시로', () => {
    expect(back({ pathname: '/memories', depth: 2 })).toEqual({ kind: 'navigate', to: '/' })
    expect(back({ pathname: '/me', depth: 0 })).toEqual({ kind: 'navigate', to: '/' })
  })

  it('안쪽 화면: 앞 화면이 있으면 그리로, 없으면 윗 화면으로', () => {
    expect(back({ pathname: '/meetups/7/chat', depth: 2 })).toEqual({ kind: 'history' })
    expect(back({ pathname: '/meetups/7/chat', depth: 0 })).toEqual({ kind: 'navigate', to: '/meetups/7' })
    expect(back({ pathname: '/password', depth: 0, signedIn: false })).toEqual({ kind: 'navigate', to: '/login/email' })
  })
})
