import { describe, expect, it } from 'vitest'
import type { MeetupStatus } from '../api/types'
import { chatLinkLocked, invitedToMeetup, myNextMeetup, quietRooms, recentGathered } from './meetup'

// 한국 시간 3월 2일 18:00 = 09:00Z
const NOW = new Date('2026-03-02T09:00:00Z')
const hours = (h: number) => new Date(NOW.getTime() + h * 3600_000).toISOString()
const mine = (id: number, at: string, status: MeetupStatus, joined = true) => ({ id, meetAt: at, status, joined })

describe('곧 모이는 내 3교시 (목록 맨 위 카드)', () => {
  it('참여한 · 아직 모이기 전 · 24시간 안 중 가장 가까운 것', () => {
    const list = [mine(1, hours(30), 'CONFIRMED'), mine(2, hours(5), 'RECRUITING'), mine(3, hours(2), 'CONFIRMED')]
    expect(myNextMeetup(list, NOW)?.id).toBe(3)
  })
  it('취소 · 무산 · 지난 것 · 참여하지 않은 것 · 24시간 넘게 남은 것은 없다', () => {
    expect(
      myNextMeetup(
        [
          mine(1, hours(2), 'CANCELED'),
          mine(2, hours(2), 'FAILED'),
          mine(3, hours(-1), 'CONFIRMED'),
          mine(4, hours(2), 'CONFIRMED', false),
          mine(5, hours(25), 'RECRUITING'),
        ],
        NOW,
      ),
    ).toBeNull()
  })
})

describe('아직 메시지가 없는 톡방', () => {
  it('톡방 목록에 없는 다가오는 내 3교시를 가까운 순으로 (무산돼도 모임 전이면 톡방이 열려 있다)', () => {
    const list = [
      mine(1, hours(48), 'RECRUITING'),
      mine(2, hours(3), 'FAILED'),
      mine(3, hours(10), 'CONFIRMED'),
      mine(4, hours(5), 'RECRUITING'),
    ]
    expect(quietRooms(list, [4], NOW).map((m) => m.id)).toEqual([2, 3, 1])
  })
  it('지난 것 · 취소 · 끝난 것 · 참여하지 않은 것은 뺀다', () => {
    const list = [
      mine(1, hours(-2), 'RECRUITING'),
      mine(2, hours(3), 'CANCELED'),
      mine(3, hours(3), 'DONE'),
      mine(4, hours(3), 'RECRUITING', false),
    ]
    expect(quietRooms(list, [], NOW)).toEqual([])
  })
})

describe('추억을 올릴 만한 최근 3교시', () => {
  it('내가 함께해서 모였던 3교시, 14일 안, 최근 순으로 3개까지', () => {
    const list = [
      mine(1, hours(-24), 'DONE'),
      mine(2, hours(-3), 'DONE'),
      mine(3, hours(-24 * 15), 'DONE'), // 15일 전
      mine(4, hours(-48), 'DONE'),
      mine(5, hours(-72), 'DONE'),
      mine(6, hours(-5), 'FAILED'),
      mine(7, hours(-6), 'DONE', false),
    ]
    expect(recentGathered(list, NOW).map((m) => m.id)).toEqual([2, 1, 4])
  })
})

describe('3교시 링크로 왔는지 (첫 화면 초대 안내)', () => {
  it('상세 · 톡방 주소만', () => {
    expect(invitedToMeetup('/meetups/12')).toBe(true)
    expect(invitedToMeetup('/meetups/12/chat')).toBe(true)
    expect(invitedToMeetup('/meetups/12?x=1')).toBe(true)
    expect(invitedToMeetup('/meetups/new')).toBe(false)
    expect(invitedToMeetup('/meetups/12abc')).toBe(false)
    expect(invitedToMeetup('/')).toBe(false)
    expect(invitedToMeetup('/my-meetups')).toBe(false)
  })
})

describe('고칠 때 오픈채팅 링크 칸을 잠그는지 (서버 seesChat 과 같게)', () => {
  const d = { hosting: false, joined: false, minPeople: 3, participantCount: 2 }
  it('연 사람 · 대학원장은 늘 고친다', () => {
    expect(chatLinkLocked({ ...d, hosting: true }, false)).toBe(false)
    expect(chatLinkLocked(d, true)).toBe(false)
  })
  it('교수는 성사된 3교시에 참여했을 때만', () => {
    expect(chatLinkLocked(d, false)).toBe(true)
    expect(chatLinkLocked({ ...d, joined: true }, false)).toBe(true) // 아직 성사 전
    expect(chatLinkLocked({ ...d, joined: true, participantCount: 3 }, false)).toBe(false)
    expect(chatLinkLocked({ ...d, joined: false, participantCount: 3 }, false)).toBe(true)
  })
})
