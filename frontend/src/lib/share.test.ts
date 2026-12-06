import { describe, expect, it } from 'vitest'
import { kakaoWay } from './kakaoShare'
import { kakaoFeed, meetupShare, shortUrl } from './share'

const ORIGIN = 'https://anam3.onrender.com'
// 모임 12월 7일 (월) 21:30 · 마감 12월 6일 (일) 22:30 (한국 시간)
const meetup = {
  id: 12,
  title: '참살이길 치맥 한잔해요',
  place: '참살이 치킨 안암본점',
  meetAt: '2026-12-07T12:30:00Z',
  deadlineAt: '2026-12-06T13:30:00Z',
  participantCount: 1,
  maxPeople: null,
  status: 'RECRUITING' as const,
}
const BEFORE_DEADLINE = new Date('2026-12-06T09:00:00Z')

describe('3교시 알리기 글', () => {
  it('제목 · 날짜 시간 · 장소 · 인원 · 마감, 마지막 줄에 링크', () => {
    const s = meetupShare(meetup, '안암3교시', ORIGIN, BEFORE_DEADLINE)
    expect(s.lines).toEqual([
      '[안암3교시] 참살이길 치맥 한잔해요',
      '12월 7일 (월) 21:30 · 참살이 치킨 안암본점',
      '1명 참여 중 · 마감 12월 6일 (일) 22:30',
    ])
    expect(s.url).toBe('https://anam3.onrender.com/meetups/12')
    expect(s.text.split('\n')).toEqual([...s.lines, s.url])
    expect(s.title).toBe('참살이길 치맥 한잔해요')
  })

  it('정원이 있으면 "지금/정원", 마감이 지났거나 끝난 3교시는 마감을 쓰지 않는다', () => {
    const full = { ...meetup, participantCount: 3, maxPeople: 4 }
    expect(meetupShare(full, '신촌3교시', ORIGIN, BEFORE_DEADLINE).lines[2]).toBe(
      '3/4명 참여 중 · 마감 12월 6일 (일) 22:30',
    )
    const after = new Date('2026-12-06T14:00:00Z')
    expect(meetupShare(full, '신촌3교시', ORIGIN, after).lines[2]).toBe('3/4명 참여 중')
    expect(meetupShare({ ...full, status: 'CANCELED' }, '신촌3교시', ORIGIN, BEFORE_DEADLINE).lines[2]).toBe(
      '3/4명 참여 중',
    )
  })

  it('미리보기 링크는 https:// 를 뺀다', () => {
    expect(shortUrl('https://anam3.onrender.com/meetups/12')).toBe('anam3.onrender.com/meetups/12')
    expect(shortUrl('http://localhost:5173/meetups/3')).toBe('localhost:5173/meetups/3')
  })

  it('카카오톡 카드: 제목은 3교시 제목, 설명은 서비스 이름 줄을 뺀 나머지, 그림은 전체 주소', () => {
    const feed = kakaoFeed(meetupShare(meetup, '안암3교시', ORIGIN, BEFORE_DEADLINE), ORIGIN)
    expect(feed).toEqual({
      title: '참살이길 치맥 한잔해요',
      description: '12월 7일 (월) 21:30 · 참살이 치킨 안암본점\n1명 참여 중 · 마감 12월 6일 (일) 22:30',
      imageUrl: 'https://anam3.onrender.com/og.png',
      imageWidth: 1200,
      imageHeight: 630,
      url: 'https://anam3.onrender.com/meetups/12',
      buttonTitle: '3교시 보기',
    })
  })
})

describe('카카오톡으로 보내기를 어떻게 하나', () => {
  it('웹은 JavaScript 키가 있을 때만', () => {
    expect(kakaoWay({ isApp: false, appShare: false, jsKey: 'abc' })).toBe('web')
    expect(kakaoWay({ isApp: false, appShare: false, jsKey: null })).toBeNull()
  })

  it('앱은 그 기능을 가진 빌드(안드로이드 새 앱)만 — 아이폰 · 예전 앱은 공유 창으로', () => {
    expect(kakaoWay({ isApp: true, appShare: true, jsKey: null })).toBe('app')
    expect(kakaoWay({ isApp: true, appShare: false, jsKey: 'abc' })).toBeNull()
  })
})
