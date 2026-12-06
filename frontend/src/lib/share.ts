// 3교시 알리기: 단톡방에 보낼 글 · 카카오톡 카드 (공유 창 components/ShareSheet.tsx)
import type { MeetupSummary } from '../api/types'
import { headcount, isLive } from './meetup'
import { formatDate, formatTime } from './time'

type ShareMeetup = Pick<
  MeetupSummary,
  'id' | 'title' | 'place' | 'meetAt' | 'deadlineAt' | 'participantCount' | 'maxPeople' | 'status'
>

export interface MeetupShare {
  title: string
  /** 보낼 글 (링크 빼고) 한 줄씩: [서비스] 제목 · 날짜 시간 · 장소 · 인원 · 마감 */
  lines: string[]
  url: string
  /** 복사하는 글: 보낼 글 + 마지막 줄에 링크 */
  text: string
}

/**
 * 단톡방에서 다음 날 봐도 틀리지 않게 '오늘·내일' 대신 날짜로 쓴다.
 * 마감은 아직 모집 중일 때만 (지난 마감을 보고 들어오지 않게)
 */
export function meetupShare(m: ShareMeetup, brand: string, origin: string, now: Date = new Date()): MeetupShare {
  const url = `${origin}/meetups/${m.id}`
  const people = `${headcount(m)} 참여 중`
  const open = isLive(m.status) && new Date(m.deadlineAt).getTime() > now.getTime()
  const lines = [
    `[${brand}] ${m.title}`,
    `${formatDate(m.meetAt)} ${formatTime(m.meetAt)} · ${m.place}`,
    open ? `${people} · 마감 ${formatDate(m.deadlineAt)} ${formatTime(m.deadlineAt)}` : people,
  ]
  return { title: m.title, lines, url, text: [...lines, url].join('\n') }
}

/** 미리보기에 보이는 링크 (https:// 는 뺀다) */
export function shortUrl(url: string): string {
  return url.replace(/^https?:\/\//, '')
}

/** 카카오톡 피드 카드 (웹 SDK · 안드로이드 앱 같은 모양) */
export interface KakaoFeed {
  title: string
  description: string
  imageUrl: string
  imageWidth: number
  imageHeight: number
  url: string
  buttonTitle: string
}

/** 카드 그림은 링크 미리보기 그림(og.png, 1200×630) — 카카오가 가져갈 수 있게 전체 주소로 */
export function kakaoFeed(share: MeetupShare, origin: string): KakaoFeed {
  return {
    title: share.title,
    description: share.lines.slice(1).join('\n'),
    imageUrl: `${origin}/og.png`,
    imageWidth: 1200,
    imageHeight: 630,
    url: share.url,
    buttonTitle: '3교시 보기',
  }
}
