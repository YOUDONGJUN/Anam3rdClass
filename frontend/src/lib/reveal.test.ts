import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { ChatMessage, MeetupDetail, PersonView } from '../api/types'
import { noticeText, placeNameIn } from './chat'
import { nearestFirst } from './geo'
import { markRevealSeen, readRevealSeen, revealOrder, shouldReveal } from './reveal'
import { formatClock } from './time'

const person = (name: string, extra: Partial<PersonView> = {}): PersonView => ({
  name,
  cohortLabel: '61기',
  departmentLabel: null,
  school: { id: 1, code: 'KU', name: '고려대학교', shortName: '고려대' },
  me: false,
  host: false,
  owner: false,
  masked: false,
  ref: 1,
  crowns: [],
  withdrawn: false,
  ...extra,
})

const meetup = (extra: Partial<MeetupDetail>): MeetupDetail =>
  ({
    id: 7,
    joined: true,
    revealed: true,
    status: 'CONFIRMED',
    participants: [person('김고대', { host: true }), person('이안암', { me: true })],
    ...extra,
  }) as MeetupDetail

describe('성사 순간 이름 공개', () => {
  // 테스트는 node 에서 돈다 — 이 폰 저장소를 메모리로 흉내 낸다
  beforeEach(() => {
    const store = new Map<string, string>()
    vi.stubGlobal('localStorage', {
      getItem: (k: string) => store.get(k) ?? null,
      setItem: (k: string, v: string) => void store.set(k, v),
      clear: () => store.clear(),
    })
  })
  afterEach(() => vi.unstubAllGlobals())

  it('함께하는 성사된 3교시에 처음 실명으로 보는 원우가 있을 때만', () => {
    expect(shouldReveal(meetup({}))).toBe(true)
    expect(shouldReveal(meetup({ joined: false }))).toBe(false)
    expect(shouldReveal(meetup({ status: 'RECRUITING', revealed: false }))).toBe(false)
    expect(shouldReveal(meetup({ status: 'DONE' }))).toBe(false)
    // 나 혼자거나, 다른 사람이 원래 이름이 보이던 대학원장뿐이면 뒤집을 이름이 없다
    expect(shouldReveal(meetup({ participants: [person('나', { me: true })] }))).toBe(false)
    expect(shouldReveal(meetup({ participants: [person('나', { me: true }), person('원장', { owner: true })] }))).toBe(false)
  })

  it('연 사람이 맨 앞, 처음 보는 원우, 원래 보이던 사람, 나는 맨 뒤', () => {
    const order = revealOrder([
      person('나', { me: true }),
      person('원장', { owner: true }),
      person('박호랑'),
      person('김고대', { host: true }),
    ])
    expect(order.map((p) => p.name)).toEqual(['김고대', '박호랑', '원장', '나'])
  })

  it('본 3교시는 이 폰에 적어 둔다 (같은 3교시는 한 번)', () => {
    expect(readRevealSeen().has(7)).toBe(false)
    markRevealSeen(7)
    markRevealSeen(7)
    markRevealSeen(9)
    expect([...readRevealSeen()]).toEqual([7, 9])
    localStorage.setItem('anam3.revealSeen', '망가진 값')
    expect(readRevealSeen().size).toBe(0)
  })
})

describe('1차 장소 확정', () => {
  const msg = (extra: Partial<ChatMessage>): ChatMessage => ({
    id: 1,
    kind: 'TEXT',
    sender: person('김고대'),
    mine: false,
    body: null,
    sticker: null,
    photos: [],
    deleted: false,
    hidden: false,
    createdAt: '2026-03-02T13:00:00Z',
    reply: null,
    reactions: [],
    ...extra,
  })

  it('메시지에서 장소 이름 꺼내기: 지도 카드 → 투표 1등 → 글 첫 줄(링크 빼고)', () => {
    expect(
      placeNameIn(msg({ body: 'https://kko.to/x', link: { url: 'https://kko.to/x', site: 'KAKAO', title: '참살이 치킨', description: null, imageUrl: null } })),
    ).toBe('참살이 치킨')
    const poll = {
      question: '어디?',
      multiple: false,
      closed: false,
      voters: 3,
      voted: false,
      options: [
        { id: 1, label: '호프', count: 1, mine: false },
        { id: 2, label: '포차', count: 2, mine: false },
      ],
    }
    expect(placeNameIn(msg({ poll }))).toBe('포차')
    expect(placeNameIn(msg({ poll: { ...poll, after: { decidedOptionId: 1, passes: 0, passed: false } } }))).toBe('호프')
    expect(placeNameIn(msg({ body: 'https://map.naver.com/abc\n  안암 포차로 가요\n둘째 줄' }))).toBe('안암 포차로 가요')
    expect(placeNameIn(msg({ body: '여기 어때요? 사람 많으면 옆집도 괜찮아요 근데 좀 멀어요' }))).toBe('')
  })

  it('톡방 안내 줄', () => {
    expect(noticeText(msg({ kind: 'PLACE', body: '참살이 치킨' }))).toBe('📍 김고대님이 장소를 확정했어요: 참살이 치킨')
    expect(noticeText(msg({ kind: 'PLACE', body: '참살이 치킨', mine: true }))).toBe('📍 장소를 확정했어요: 참살이 치킨')
  })
})

describe('모집 마감 시각 · 가까운 순', () => {
  const now = new Date('2026-03-02T09:00:00Z') // 한국 18:00

  it('오늘이면 시각만, 아니면 날짜와 함께', () => {
    expect(formatClock('2026-03-02T09:30:00Z', now)).toBe('18:30')
    expect(formatClock('2026-03-03T09:30:00Z', now)).toBe('내일 18:30')
  })

  it('기준점에서 가까운 순 (모르면 그대로)', () => {
    const origin = { lat: 37.5868, lng: 127.0297 }
    const far = { name: '신촌', location: { lat: 37.5597, lng: 126.9423 } }
    const near = { name: '안암', location: { lat: 37.587, lng: 127.03 } }
    expect(nearestFirst([far, near], origin).map((x) => x.name)).toEqual(['안암', '신촌'])
    expect(nearestFirst([far, near], null).map((x) => x.name)).toEqual(['신촌', '안암'])
  })
})
