import type { NavigateFunction } from 'react-router'

/**
 * 뒤로가기 규칙 — 화면의 [뒤로] 버튼 · 안드로이드 뒤로(버튼 · 가장자리 밀기) · 아이폰 밀어서 뒤로가 같이 쓴다.
 * - 앞 화면이 앱 안에 있으면 그 화면으로
 * - 없으면(공유 링크 · 새로고침으로 바로 들어옴) 그 화면의 윗 화면으로
 * - 하단 메뉴 탭의 첫 화면은 뒤로 갈 곳이 없다: 아이폰은 밀어도 가지 않고,
 *   안드로이드는 3교시로 → 3교시(로그인 전에는 첫 화면)에서는 앱을 내린다
 */

/** 하단 메뉴 탭의 첫 화면 + 로그인 전 첫 화면 */
const TAB_ROOTS = new Set(['/', '/my-meetups', '/memories', '/me', '/welcome'])

/** 앱을 내리는 화면 (안드로이드 뒤로) */
const HOME_ROOTS = new Set(['/', '/welcome'])

export function isTabRoot(pathname: string): boolean {
  return TAB_ROOTS.has(pathname)
}

/**
 * 이 앱 안에서 몇 번째 화면인지 (React Router 가 history.state.idx 에 센다).
 * 0 이면 앞 화면이 없거나 앱 밖(카카오 로그인 창 등)이다
 */
export function inAppDepth(state: unknown = typeof window === 'undefined' ? null : window.history.state): number {
  const idx = (state as { idx?: unknown } | null)?.idx
  return typeof idx === 'number' && idx > 0 ? idx : 0
}

/** 앞 화면이 없을 때 갈 윗 화면 */
export function parentPath(pathname: string, signedIn: boolean): string {
  const home = signedIn ? '/' : '/welcome'
  const meetupChild = /^\/meetups\/(\d+)\/(chat|edit|checkin)$/.exec(pathname)
  if (meetupChild) return `/meetups/${meetupChild[1]}`
  const noticeEdit = /^\/notices\/(\d+)\/edit$/.exec(pathname)
  if (noticeEdit) return `/notices/${noticeEdit[1]}`
  if (/^\/notices\/(new|\d+)$/.test(pathname)) return '/notices'
  switch (pathname) {
    case '/places':
    case '/recap':
      return '/me'
    case '/password':
      return signedIn ? '/me' : '/login/email'
    case '/terms':
    case '/privacy':
      return signedIn ? '/me' : '/welcome'
    case '/login/email':
    case '/signup':
      return '/welcome'
    default:
      return home
  }
}

/** 화면의 [뒤로] 버튼: 앞 화면으로, 없으면 fallback 으로 (바꿔 끼워서 뒤로가기에 같은 화면이 쌓이지 않게) */
export function goBack(navigate: NavigateFunction, fallback: string) {
  if (inAppDepth() > 0) void navigate(-1)
  else void navigate(fallback, { replace: true })
}

export interface ScreenState {
  pathname: string
  /** inAppDepth() */
  depth: number
  /** 창(dialog)이 열려 있다 */
  dialogOpen: boolean
  /** 쓰던 내용이 있다 (나가기 전에 물어야 한다) */
  guarded: boolean
}

/**
 * 아이폰: 지금 화면 왼쪽 끝을 밀어서 뒤로 가도 되는지.
 * 밀기는 웹뷰가 바로 앞 화면으로 넘기므로, 묻거나 창을 먼저 닫아야 하는 때는 막는다
 */
export function canSwipeBack({ pathname, depth, dialogOpen, guarded }: ScreenState): boolean {
  return depth > 0 && !isTabRoot(pathname) && !dialogOpen && !guarded
}

export type BackAction =
  | { kind: 'close-dialog' }
  | { kind: 'ask-leave' }
  | { kind: 'minimize' }
  | { kind: 'history' }
  | { kind: 'navigate'; to: string }

/**
 * 안드로이드 뒤로: 창 닫기 → 쓰던 내용이 있으면 묻기 → 앞 화면 → (탭 첫 화면이면) 3교시 → 3교시면 앱 내리기.
 * ask-leave 는 물어보고 "나간다"면 askedLeave 로 다시 부른다
 */
export function androidBackAction(s: ScreenState & { signedIn: boolean; askedLeave?: boolean }): BackAction {
  if (s.dialogOpen) return { kind: 'close-dialog' }
  if (s.guarded && !s.askedLeave) return { kind: 'ask-leave' }
  if (HOME_ROOTS.has(s.pathname)) return { kind: 'minimize' }
  if (isTabRoot(s.pathname)) return { kind: 'navigate', to: s.signedIn ? '/' : '/welcome' }
  if (s.depth > 0) return { kind: 'history' }
  return { kind: 'navigate', to: parentPath(s.pathname, s.signedIn) }
}
