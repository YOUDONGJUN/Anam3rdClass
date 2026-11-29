// 웹 푸시: 앱이 아닌 브라우저(PC · 안드로이드 크롬 · 홈 화면에 추가한 아이폰 사파리)로 알림 받기.
// 서비스 워커(public/sw.js)는 알림만 받는다 — 화면 파일을 저장하지 않아서 배포하면 바로 새 화면이 뜬다.
import { api } from '../api/client'
import { isApp } from './native'

export type WebPushState =
  /** 이 브라우저는 웹 푸시를 못 쓴다 */
  | 'unsupported'
  /** 아이폰 · 아이패드 사파리: 홈 화면에 추가해야 알림을 받을 수 있다 */
  | 'ios-install'
  /** 아직 묻지 않았다 */
  | 'default'
  | 'granted'
  | 'denied'

const SW_URL = '/sw.js'

function isIos(): boolean {
  const ua = navigator.userAgent
  return /iPhone|iPad|iPod/.test(ua) || (ua.includes('Macintosh') && navigator.maxTouchPoints > 1)
}

function isStandalone(): boolean {
  return (
    window.matchMedia?.('(display-mode: standalone)').matches === true ||
    (navigator as Navigator & { standalone?: boolean }).standalone === true
  )
}

export function webPushSupported(): boolean {
  return (
    !isApp &&
    typeof window !== 'undefined' &&
    'serviceWorker' in navigator &&
    'PushManager' in window &&
    'Notification' in window &&
    window.isSecureContext
  )
}

export function webPushState(): WebPushState {
  if (isApp || typeof window === 'undefined') return 'unsupported'
  if (!webPushSupported()) return isIos() && !isStandalone() ? 'ios-install' : 'unsupported'
  const p = Notification.permission
  return p === 'granted' ? 'granted' : p === 'denied' ? 'denied' : 'default'
}

/** base64url → 바이트 (applicationServerKey) */
export function keyBytes(base64url: string): Uint8Array<ArrayBuffer> {
  const pad = '='.repeat((4 - (base64url.length % 4)) % 4)
  const raw = atob((base64url + pad).replace(/-/g, '+').replace(/_/g, '/'))
  const out = new Uint8Array(new ArrayBuffer(raw.length))
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i)
  return out
}

function b64url(buffer: ArrayBuffer | null): string {
  if (!buffer) return ''
  let s = ''
  for (const b of new Uint8Array(buffer)) s += String.fromCharCode(b)
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

async function registration(): Promise<ServiceWorkerRegistration> {
  const existing = await navigator.serviceWorker.getRegistration('/')
  if (existing) return existing
  await navigator.serviceWorker.register(SW_URL, { scope: '/' })
  return navigator.serviceWorker.ready
}

let lastEndpoint: string | null = null

/** 이 브라우저의 푸시 주소 (구독했을 때만) — 로그아웃할 때 서버에서 지운다 */
export function currentWebEndpoint(): string | null {
  return lastEndpoint
}

/** 구독을 만들거나(없으면) 그대로 쓰고, 서버에 알린다 */
async function subscribeAndSend(): Promise<void> {
  const reg = await registration()
  const { publicKey } = await api<{ publicKey: string }>('/api/push/web-key')
  const key = keyBytes(publicKey)
  let sub = await reg.pushManager.getSubscription()
  // 서버 키가 바뀌었으면(드묾) 예전 구독은 버린다
  const current = sub?.options.applicationServerKey
  if (sub && current && b64url(current) !== publicKey) {
    await sub.unsubscribe().catch(() => {})
    sub = null
  }
  if (!sub) sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: key })
  lastEndpoint = sub.endpoint
  await api('/api/me/push/web', {
    method: 'POST',
    body: { endpoint: sub.endpoint, p256dh: b64url(sub.getKey('p256dh')), auth: b64url(sub.getKey('auth')) },
  })
}

/** [알림 켜기]: 권한을 묻고(버튼을 누른 그 자리에서 불러야 한다) 이 브라우저를 등록한다 */
export async function enableWebPush(): Promise<WebPushState> {
  const state = webPushState()
  if (state === 'unsupported' || state === 'ios-install' || state === 'denied') return state
  const permission = state === 'granted' ? 'granted' : await Notification.requestPermission()
  if (permission !== 'granted') return permission === 'denied' ? 'denied' : 'default'
  await subscribeAndSend()
  return 'granted'
}

/** 로그인한 채로 화면을 열 때마다: 이미 허락했으면 구독을 서버에 다시 알린다 (브라우저가 주소를 바꿨을 수 있다) */
export async function syncWebPush(): Promise<void> {
  if (webPushState() !== 'granted') return
  try {
    await subscribeAndSend()
  } catch {
    // 다음에 다시
  }
}

/** 이 브라우저로는 그만 받기 (권한은 브라우저 설정에 남는다) */
export async function disableWebPush(): Promise<void> {
  if (!webPushSupported()) return
  const reg = await navigator.serviceWorker.getRegistration('/')
  const sub = await reg?.pushManager.getSubscription()
  if (!sub) return
  const endpoint = sub.endpoint
  await sub.unsubscribe().catch(() => {})
  lastEndpoint = null
  await api('/api/push/unregister', { method: 'POST', body: { token: endpoint } }).catch(() => {})
}

/** 이 브라우저가 지금 구독 중인지 */
export async function isWebPushOn(): Promise<boolean> {
  if (webPushState() !== 'granted') return false
  const reg = await navigator.serviceWorker.getRegistration('/')
  const sub = await reg?.pushManager.getSubscription()
  if (sub) lastEndpoint = sub.endpoint
  return !!sub
}

/** 알림을 누르면 서비스 워커가 열린 화면에 "이 주소로 가 줘"라고 보낸다 */
export function listenWebPushClicks(navigate: (path: string) => void): () => void {
  if (!webPushSupported()) return () => {}
  const onMessage = (e: MessageEvent) => {
    const data = e.data as { type?: string; path?: string } | null
    if (data?.type === 'navigate' && typeof data.path === 'string' && data.path.startsWith('/')) navigate(data.path)
  }
  navigator.serviceWorker.addEventListener('message', onMessage)
  return () => navigator.serviceWorker.removeEventListener('message', onMessage)
}
