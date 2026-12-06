// 장소를 지도 앱에서 보기. 장소 검색에서 고른 3교시는 좌표가 있어 카카오맵이 그 자리를 바로 연다.
// 좌표가 없으면(직접 쓴 장소) 장소 이름으로 검색 화면을 연다 (API 키 필요 없음).
// 연 사람이 지도 링크(카카오맵 · 네이버지도)를 붙였으면 고르지 않고 그 링크를 바로 연다.
// 앱에서는 바깥 브라우저(또는 깔려 있는 지도 앱)로 열린다.
import type { GeoPoint } from '../api/types'

export interface MapProvider {
  label: string
  /** 지도 앱 색 (작은 네모) */
  color: string
  url: (place: string, location?: GeoPoint | null) => string
}

export const MAP_PROVIDERS: readonly MapProvider[] = [
  {
    label: '카카오맵',
    color: '#ffcd00',
    url: (place, location) =>
      location
        ? `https://map.kakao.com/link/map/${encodeURIComponent(place.trim().replaceAll(',', ' '))},${location.lat},${location.lng}`
        : `https://map.kakao.com/link/search/${encodeURIComponent(place.trim())}`,
  },
  {
    label: '네이버지도',
    color: '#03c75a',
    url: (place) => `https://map.naver.com/p/search/${encodeURIComponent(place.trim())}`,
  },
]

export type MapSite = 'KAKAO' | 'NAVER'

/** 서버(PlaceLinks)와 같은 목록: 이 주소만 지도 링크로 받는다 */
const KAKAO_HOSTS = new Set(['place.map.kakao.com', 'kko.to', 'map.kakao.com', 'm.map.kakao.com'])
const NAVER_HOSTS = new Set(['naver.me', 'map.naver.com', 'm.map.naver.com', 'm.place.naver.com', 'pcmap.place.naver.com'])

export const MAP_SITE: Record<MapSite, { label: string; color: string }> = {
  KAKAO: { label: '카카오맵', color: '#ffcd00' },
  NAVER: { label: '네이버지도', color: '#03c75a' },
}

/** 지도 링크면 어느 지도인지 (https 만), 아니면 null */
export function mapSiteOf(text: string | null | undefined): MapSite | null {
  const s = text?.trim()
  if (!s || !s.startsWith('https://') || /\s/.test(s) || s.length > 300) return null
  let host: string
  try {
    host = new URL(s).hostname.toLowerCase()
  } catch {
    return null
  }
  if (KAKAO_HOSTS.has(host)) return 'KAKAO'
  return NAVER_HOSTS.has(host) ? 'NAVER' : null
}

/** 글 속 첫 지도 링크 (없으면 null). 끝에 붙은 문장부호는 뗀다 */
export function findMapUrl(text: string): string | null {
  for (const m of text.matchAll(/https?:\/\/[^\s<>"']+/g)) {
    const url = m[0].replace(/[.,!?;:)\]}>'"」』]+$/, '').replace(/^http:\/\//, 'https://')
    if (mapSiteOf(url)) return url
  }
  return null
}

/**
 * 붙여 넣은 글에서 지도 링크와 가게 이름을 나눈다.
 * 지도 앱의 공유 글("[네이버지도]\n○○포차\n서울 성북구 …\nhttps://naver.me/…")이면 첫 줄 이름을 쓴다.
 * 링크만 붙였으면 이름은 빈 글자.
 */
export function splitPlacePaste(text: string): { url: string; name: string } | null {
  const url = findMapUrl(text)
  if (!url) return null
  const lines = text
    .replace(/https?:\/\/[^\s<>"']+/g, '\n')
    .split(/\r?\n/)
    .map((l) => l.replace(/^\s*\[(네이버\s*지도|카카오\s*맵|NAVER\s*Map|Kakao\s*Map)\]\s*/i, '').trim())
    .filter((l) => l.length > 0)
  return { url, name: (lines[0] ?? '').slice(0, 60) }
}

/** 장소 칸에 이름 대신 지도 링크만 들어간 예전 3교시: 링크 대신 "네이버지도 장소"처럼 보여 준다 */
export function placeLabel(place: string): string {
  const site = mapSiteOf(place)
  return site ? `${MAP_SITE[site].label} 장소` : place
}
