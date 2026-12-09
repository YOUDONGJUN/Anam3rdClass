// 3교시 열기 화면의 장소 추천: 우리 학교에서 많이 쓴 장소가 먼저, 남는 자리는 학교 근처 기본 장소로.
import type { GeoPoint, PlaceSuggestion } from '../api/types'
import { mapSiteOf } from './map'

export const PLACE_SUGGESTIONS = 8

/** 장소 칸의 값: 이름 + 장소 검색에서 고른 위치·지역 (직접 쓰면 위치 없음) */
export interface PlaceValue {
  place: string
  location: GeoPoint | null
  region: string | null
  /** 붙인 지도 링크 (카카오맵 · 네이버지도). 링크를 받는 칸에서만 (없으면 null) */
  url?: string | null
}

/** 앞뒤 공백 · 띄어쓰기 · 대소문자만 다른 이름은 같은 가게 (서버의 PlaceFavorite.keyOf 와 같다) */
export const placeKey = (name: string) => name.trim().toLowerCase().replace(/\s+/g, ' ')
const keyOf = placeKey

/** 많이 쓴 장소(서버 순서) 다음 기본 장소. 앞뒤 공백·대소문자만 다른 것은 하나로, limit 개까지 */
export function mergePlaces(
  popular: readonly PlaceSuggestion[],
  presets: readonly string[],
  limit = PLACE_SUGGESTIONS,
): PlaceSuggestion[] {
  const seen = new Set<string>()
  const result: PlaceSuggestion[] = []
  const all: PlaceSuggestion[] = [...popular, ...presets.map((name) => ({ name, location: null, region: null }))]
  for (const raw of all) {
    const name = raw.name.trim()
    const key = keyOf(name)
    // 장소 칸에 지도 링크만 써 넣은 예전 3교시는 가게 이름이 아니라서 뺀다
    if (!name || seen.has(key) || mapSiteOf(name)) continue
    seen.add(key)
    result.push({ ...raw, name })
    if (result.length >= limit) break
  }
  return result
}
