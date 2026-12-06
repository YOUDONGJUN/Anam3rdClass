import { describe, expect, it } from 'vitest'
import { findMapUrl, mapSiteOf, placeLabel, splitPlacePaste } from './map'
import { mergePlaces } from './places'

describe('지도 링크', () => {
  it('카카오맵 · 네이버지도 https 주소만 지도 링크로 본다', () => {
    expect(mapSiteOf('https://naver.me/GoDsa5ML')).toBe('NAVER')
    expect(mapSiteOf('https://map.naver.com/p/entry/place/1950686301')).toBe('NAVER')
    expect(mapSiteOf('https://kko.to/abc123')).toBe('KAKAO')
    expect(mapSiteOf('https://place.map.kakao.com/12345')).toBe('KAKAO')
    expect(mapSiteOf('http://naver.me/GoDsa5ML')).toBeNull()
    expect(mapSiteOf('https://naver.me.evil.example/x')).toBeNull()
    expect(mapSiteOf('참살이길 치킨집')).toBeNull()
    expect(mapSiteOf(null)).toBeNull()
  })

  it('글 속 첫 지도 링크를 꺼내고 끝 문장부호는 뗀다', () => {
    expect(findMapUrl('여기 어때요 https://naver.me/GoDsa5ML!')).toBe('https://naver.me/GoDsa5ML')
    expect(findMapUrl('http://kko.to/abc')).toBe('https://kko.to/abc')
    expect(findMapUrl('https://example.com/a https://kko.to/b')).toBe('https://kko.to/b')
    expect(findMapUrl('링크 없음')).toBeNull()
  })

  it('지도 앱 공유 글에서 가게 이름과 링크를 나눈다', () => {
    expect(splitPlacePaste('[네이버지도]\n○○포차 안암본점\n서울 성북구 고려대로 1\nhttps://naver.me/GoDsa5ML')).toEqual({
      url: 'https://naver.me/GoDsa5ML',
      name: '○○포차 안암본점',
    })
    expect(splitPlacePaste('[카카오맵] △△호프\nhttps://kko.to/abc')).toEqual({ url: 'https://kko.to/abc', name: '△△호프' })
    expect(splitPlacePaste('https://naver.me/GoDsa5ML')).toEqual({ url: 'https://naver.me/GoDsa5ML', name: '' })
    expect(splitPlacePaste('그냥 가게 이름')).toBeNull()
  })

  it('장소 칸에 링크만 들어간 예전 3교시는 "네이버지도 장소"로 보이고 추천에서 빠진다', () => {
    expect(placeLabel('https://naver.me/GoDsa5ML')).toBe('네이버지도 장소')
    expect(placeLabel('https://kko.to/abc')).toBe('카카오맵 장소')
    expect(placeLabel('참살이길')).toBe('참살이길')
    const named = (name: string) => ({ name, location: null, region: null })
    expect(mergePlaces([named('https://naver.me/GoDsa5ML'), named('참살이길')], []).map((p) => p.name)).toEqual([
      '참살이길',
    ])
  })
})
