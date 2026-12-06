// 카카오톡으로 보내기 (카카오톡의 친구 · 채팅방 고르기 화면이 바로 뜬다)
//   웹(폰 브라우저 · PC): 카카오 JavaScript SDK — 키는 서버 설정(KAKAO_JS_KEY), 카카오에 등록한 JavaScript SDK 도메인에서만 동작
//   안드로이드 앱: 앱 기능(AnamNativePlugin.kt kakaoShare) — 이 기능이 있는 빌드부터
//   아이폰 앱 · 예전 안드로이드 앱: 없음 → 폰 공유 창(그 안에 카카오톡이 있다)
import type { KakaoFeed } from './share'

/**
 * SDK 는 카카오 CDN 대신 우리 서버(public/vendor)에 둔다 — 화면 보안 정책(CSP)이 우리 서버 스크립트만 받는다.
 * 해시는 카카오 문서(developers.kakao.com › JavaScript › 다운로드)에 적힌 그 버전의 무결성 값. 버전을 올리면 둘 다 바꾼다
 */
export const KAKAO_SDK_SRC = '/vendor/kakao-sdk-2.8.5.min.js'
export const KAKAO_SDK_INTEGRITY = 'sha384-v6JKY3z4FUkWq21oZDHZe74YvuPk/WUrVLrDHTBojHXClOSa3iXy7sCXPY1jkFbj'

export type KakaoWay = 'app' | 'web' | null

export function kakaoWay({
  isApp,
  appShare,
  jsKey,
}: {
  isApp: boolean
  /** 앱이 카카오톡 보내기 기능을 가진 빌드인지 */
  appShare: boolean
  jsKey: string | null
}): KakaoWay {
  if (isApp) return appShare ? 'app' : null
  return jsKey ? 'web' : null
}

interface KakaoSdk {
  init(key: string): void
  isInitialized(): boolean
  Share: { sendDefault(settings: object): void }
}

declare global {
  interface Window {
    Kakao?: KakaoSdk
  }
}

let loading: Promise<KakaoSdk> | null = null

/** SDK 를 한 번만 불러 초기화한다. 실패하면 다음에 다시 시도한다 */
export function loadKakaoSdk(jsKey: string): Promise<KakaoSdk> {
  loading ??= new Promise<KakaoSdk>((resolve, reject) => {
    const script = document.createElement('script')
    script.src = KAKAO_SDK_SRC
    script.integrity = KAKAO_SDK_INTEGRITY
    script.async = true
    script.onload = () => {
      const kakao = window.Kakao
      if (!kakao) {
        reject(new Error('카카오를 불러오지 못했어요'))
        return
      }
      if (!kakao.isInitialized()) kakao.init(jsKey)
      resolve(kakao)
    }
    script.onerror = () => reject(new Error('카카오를 불러오지 못했어요'))
    document.head.appendChild(script)
  }).catch((e: unknown) => {
    loading = null
    throw e
  })
  return loading
}

/** 웹: 폰은 카카오톡 앱이, PC 는 카카오 창이 열린다 */
export function sendKakaoWeb(kakao: KakaoSdk, feed: KakaoFeed) {
  const link = { mobileWebUrl: feed.url, webUrl: feed.url }
  kakao.Share.sendDefault({
    objectType: 'feed',
    content: {
      title: feed.title,
      description: feed.description,
      imageUrl: feed.imageUrl,
      imageWidth: feed.imageWidth,
      imageHeight: feed.imageHeight,
      link,
    },
    buttons: [{ title: feed.buttonTitle, link }],
  })
}
