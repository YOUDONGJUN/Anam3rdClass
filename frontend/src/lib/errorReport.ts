// 화면에서 난 오류를 서버(대학원장의 관리 > 오류)로 알린다. 글 내용·토큰은 보내지 않는다 — 오류 메시지와 코드 위치만.
import { isApp } from './native'

const MAX_PER_SESSION = 10
const sent = new Set<string>()

/** 브라우저 확장 · 광고 차단기 · 네트워크 끊김처럼 우리가 고칠 수 없는 것 */
const IGNORE = [
  /ResizeObserver loop/i,
  /^Script error\.?$/i,
  /extension:\/\//i,
  /Load failed|Failed to fetch|NetworkError/i,
  /Importing a module script failed|Failed to fetch dynamically imported module/i,
  /AbortError/i,
]

export function shouldReport(message: string, stack = ''): boolean {
  if (!message) return false
  return !IGNORE.some((re) => re.test(message) || re.test(stack))
}

export function reportError(error: unknown, extra?: string) {
  try {
    const err = error instanceof Error ? error : new Error(String(error))
    const message = (extra ? `${extra}: ` : '') + (err.message || err.name || '알 수 없는 오류')
    const stack = err.stack ?? ''
    if (!shouldReport(message, stack)) return
    const key = message + '|' + stack.split('\n')[1]
    if (sent.has(key) || sent.size >= MAX_PER_SESSION) return
    sent.add(key)
    const body = JSON.stringify({
      source: isApp ? 'APP' : 'WEB',
      message: message.slice(0, 2000),
      stack: stack.slice(0, 8000),
      path: window.location.pathname,
    })
    const base = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/$/, '')
    void fetch(base + '/api/client-errors', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body,
      keepalive: true,
    }).catch(() => {})
  } catch {
    // 오류를 알리다 난 오류는 버린다
  }
}

/** 앱이 시작할 때 한 번 */
export function installErrorReporting() {
  if (import.meta.env.DEV) return
  window.addEventListener('error', (e) => reportError(e.error ?? e.message))
  window.addEventListener('unhandledrejection', (e) => reportError(e.reason, '처리 안 된 Promise'))
}
