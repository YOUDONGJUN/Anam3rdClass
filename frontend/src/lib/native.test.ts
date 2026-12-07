import { describe, expect, it } from 'vitest'
import { appleFullName, appPathFromUrl, isApp } from './native'

describe('앱 링크', () => {
  it('웹(테스트)에서는 앱이 아니다', () => {
    expect(isApp).toBe(false)
  })

  it('우리 서버 주소의 링크만 앱 안 화면으로 연다', () => {
    const origin = 'https://anam3.onrender.com'
    expect(appPathFromUrl('https://anam3.onrender.com/meetups/12', origin)).toBe('/meetups/12')
    expect(appPathFromUrl('https://anam3.onrender.com/notices/3?x=1#top', origin)).toBe('/notices/3?x=1#top')
    expect(appPathFromUrl('https://open.kakao.com/o/abc', origin)).toBeNull()
    expect(appPathFromUrl('http://anam3.onrender.com/meetups/12', origin)).toBeNull()
    expect(appPathFromUrl('not a url', origin)).toBeNull()
  })
})

describe('Apple 이 알려 준 이름', () => {
  it('한글이면 성과 이름을 붙이고, 영문이면 이름 성 순서', () => {
    expect(appleFullName('고대', '김')).toBe('김고대')
    expect(appleFullName(' Godae ', 'Kim')).toBe('Godae Kim')
    expect(appleFullName('고대', null)).toBe('고대')
  })

  it('가입 이름 규칙에 안 맞거나 없으면 null (그때만 이름을 묻는다)', () => {
    expect(appleFullName(undefined, undefined)).toBeNull()
    expect(appleFullName('김', '')).toBeNull()
    expect(appleFullName('Godae.', 'Kim')).toBeNull()
    expect(appleFullName('A'.repeat(15), 'B'.repeat(10))).toBeNull()
  })
})
