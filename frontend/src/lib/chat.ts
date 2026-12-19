import type { ChatMessage, ChatQuote, MeetupStatus, ReactionKind } from '../api/types'
import { formatWon } from './settlement'
import { stickerOf } from './stickers'
import { formatDate, kstDayKey } from './time'

/** 같은 사람이 이 시간 안에 이어 보낸 메시지는 한 덩어리로 (이름·시각을 한 번만) */
const GROUP_GAP_MS = 3 * 60_000

/** 손가락이 주로 쓰이는 기기인지 (폰: 길게 눌러 메뉴 · Enter 는 줄바꿈 / PC: 눌러 메뉴 · Enter 는 보내기) */
export const coarsePointer = typeof window !== 'undefined' && Boolean(window.matchMedia?.('(pointer: coarse)').matches)

export interface ChatRow {
  message: ChatMessage
  /** 날이 바뀌면 그 날짜 ("3월 2일 (월)") */
  dayBreak: string | null
  /** 덩어리의 첫 메시지 — 이름을 보인다 */
  first: boolean
  /** 덩어리의 마지막 메시지 — 시각을 보인다 */
  last: boolean
}

/** "○○님이 들어왔어요" 같은 안내 줄 */
export function isNotice(m: ChatMessage): boolean {
  return m.kind !== 'TEXT'
}

function sameGroup(a: ChatMessage, b: ChatMessage) {
  return (
    !isNotice(a) &&
    !isNotice(b) &&
    a.mine === b.mine &&
    a.sender.name === b.sender.name &&
    a.sender.ref === b.sender.ref &&
    kstDayKey(a.createdAt) === kstDayKey(b.createdAt) &&
    new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime() <= GROUP_GAP_MS
  )
}

export function groupMessages(messages: ChatMessage[]): ChatRow[] {
  return messages.map((message, i) => {
    const prev = messages[i - 1]
    const next = messages[i + 1]
    const dayBreak =
      !prev || kstDayKey(prev.createdAt) !== kstDayKey(message.createdAt) ? formatDate(message.createdAt) : null
    return {
      message,
      dayBreak,
      first: !prev || dayBreak !== null || !sameGroup(prev, message),
      last: !next || !sameGroup(message, next),
    }
  })
}

export function noticeText(m: ChatMessage): string {
  if (m.kind === 'PLACE') return `📍 ${m.mine ? '' : `${m.sender.name}님이 `}장소를 확정했어요: ${m.body ?? ''}`
  if (m.kind === 'SETTLE') {
    const each = Number(m.body)
    const amount = Number.isFinite(each) && m.body ? ` · 1인 ${formatWon(each)}` : ''
    return `💸 ${m.mine ? '' : `${m.sender.name}님이 `}정산을 요청했어요${amount}`
  }
  // 내가 한 일은 "내가" (톡방 목록 미리보기와 같게)
  const who = m.mine ? '내가' : `${m.sender.name}님이`
  if (m.kind === 'HOST') return `👑 ${who} 연 사람이 됐어요`
  return `${who} ${m.kind === 'JOIN' ? '들어왔어요' : '나갔어요'}`
}

/** 글을 못 쓰는 톡방의 까닭 (서버 규칙: 취소 · 모이지 못하고 모임 시간이 지남 · 모인 지 7일이 지남) */
export function readOnlyText(status: MeetupStatus): string {
  if (status === 'CANCELED') return '취소된 3교시라 읽기만 할 수 있어요'
  if (status === 'CONFIRMED' || status === 'DONE') return '모인 지 7일이 지난 톡방이라 읽기만 할 수 있어요'
  return '모이지 못한 3교시라 읽기만 할 수 있어요'
}

/** 글에서 장소 이름으로 가져오는 길이 (넘으면 문장이라고 본다) */
const PLACE_FROM_TEXT = 25

/**
 * 이 메시지에서 장소 이름 꺼내기 (연 사람이 "1차 장소로 정하기"를 누를 때 칸에 미리 넣는다):
 * 지도 링크 카드의 이름 → 2차 카드에서 정한 곳 · 투표 1등 → 짧은 글 첫 줄 (주소 링크는 뺀다).
 * 긴 글은 장소 이름이 아닐 가능성이 커서 비워 둔다 (칸에서 찾아 고른다)
 */
export function placeNameIn(m: ChatMessage): string {
  if (m.link?.title) return m.link.title.trim().slice(0, 60)
  if (m.poll) {
    const decided = m.poll.after?.decidedOptionId
    const pick =
      m.poll.options.find((o) => o.id === decided) ??
      m.poll.options.reduce<(typeof m.poll.options)[number] | null>((best, o) => (o.count > (best?.count ?? 0) ? o : best), null)
    return pick?.label ?? ''
  }
  const line = (m.body ?? '').split('\n').map((l) => l.replace(/https?:\/\/\S+/g, '').trim()).find(Boolean) ?? ''
  return line.length <= PLACE_FROM_TEXT ? line : ''
}

/** 톡방 목록·알림에 보일 한 줄 */
export function previewOf(message: ChatMessage): string {
  if (isNotice(message)) return noticeText(message)
  if (message.deleted) return '삭제된 메시지예요'
  if (message.hidden) return '차단한 원우의 메시지예요'
  if (message.sticker) return `(이모티콘) ${stickerOf(message.sticker)?.label ?? ''}`.trim()
  if (message.body) return message.body
  return `사진 ${message.photos.length}장`
}

/**
 * 이 메시지를 아직 안 읽은 사람 수 (카톡의 숫자 1). reads: 나 말고 함께하는 원우들이 각자 마지막으로 읽은 메시지 번호.
 * 보낸 사람은 보낸 순간 읽은 것으로, 나중에 들어온 사람은 들어온 순간까지 읽은 것으로 서버가 쳐 둔다.
 * 안내 줄 · 지운 메시지는 세지 않는다
 */
export function unreadCount(message: ChatMessage, reads: number[]): number {
  if (isNotice(message) || message.deleted) return 0
  return reads.reduce((n, r) => (r < message.id ? n + 1 : n), 0)
}

/** 공감 여섯 가지 (서버 ChatReactionKind 와 같은 순서) */
export const REACTIONS: { reaction: ReactionKind; emoji: string; label: string }[] = [
  { reaction: 'HEART', emoji: '❤️', label: '하트' },
  { reaction: 'LIKE', emoji: '👍', label: '좋아요' },
  { reaction: 'CHECK', emoji: '✅', label: '확인' },
  { reaction: 'LOL', emoji: '😂', label: '웃겨요' },
  { reaction: 'WOW', emoji: '😮', label: '놀라워요' },
  { reaction: 'SAD', emoji: '😢', label: '슬퍼요' },
]

export function reactionEmoji(reaction: ReactionKind): string {
  return REACTIONS.find((r) => r.reaction === reaction)?.emoji ?? '❤️'
}

/** 내 공감 (없으면 null) */
export function myReaction(m: ChatMessage): ReactionKind | null {
  return m.reactions.find((r) => r.mine)?.reaction ?? null
}

/** 같은 공감을 다시 누르면 빼고, 다른 것을 누르면 바꾼다 */
export function nextReaction(m: ChatMessage, pressed: ReactionKind): ReactionKind | null {
  return myReaction(m) === pressed ? null : pressed
}

/** 서버 답을 기다리지 않고 화면에 먼저: 내 공감을 next 로 바꾼 메시지 */
export function withReaction(m: ChatMessage, next: ReactionKind | null): ChatMessage {
  const mine = myReaction(m)
  const counts = new Map(m.reactions.map((r) => [r.reaction, r.count]))
  if (mine) counts.set(mine, (counts.get(mine) ?? 1) - 1)
  if (next) counts.set(next, (counts.get(next) ?? 0) + 1)
  const reactions = REACTIONS.filter((r) => (counts.get(r.reaction) ?? 0) > 0).map((r) => ({
    reaction: r.reaction,
    count: counts.get(r.reaction) as number,
    mine: r.reaction === next,
  }))
  return { ...m, reactions }
}

/** 답장할 때 입력창 위에 보일 원래 메시지 */
export function quoteOf(m: ChatMessage): ChatQuote {
  return { id: m.id, sender: m.sender.name, mine: m.mine, preview: previewOf(m) }
}

/** "김*대에게 답장" · "나에게 답장" */
export function replyLabel(q: ChatQuote): string {
  return q.mine ? '나에게 답장' : `${q.sender}에게 답장`
}

/** 메시지를 지웠다: 그 메시지와, 그것을 인용한 답장들의 한 줄을 바꾼다 */
export function markDeleted(messages: ChatMessage[], id: number): ChatMessage[] {
  return messages.map((m) =>
    m.id === id
      ? { ...m, deleted: true, body: null, sticker: null, photos: [], reactions: [], reply: null }
      : m.reply?.id === id
        ? { ...m, reply: { ...m.reply, preview: '삭제된 메시지예요' } }
        : m,
  )
}

// ---------------- @멘션 ----------------

/** 고른 원우 (이름은 이 화면에 보이는 그대로 — 가려졌으면 가린 이름) */
export interface MentionPick {
  name: string
  ref: number
}

/**
 * 커서 앞에서 쓰는 중인 "@검색어" (없으면 null). "@" 앞은 글 처음이거나 띄어쓰기여야 하고, 검색어에는 띄어쓰기가 없다.
 * 예: "7시 @이안" (커서 끝) → { start: 3, query: '이안' }
 */
export function mentionQuery(text: string, caret: number): { start: number; query: string } | null {
  const before = text.slice(0, caret)
  const at = before.lastIndexOf('@')
  if (at < 0) return null
  if (at > 0 && !/\s/.test(before[at - 1])) return null
  const query = before.slice(at + 1)
  if (/\s/.test(query) || query.length > 12) return null
  return { start: at, query }
}

/** 보낼 글에 "@이름"이 아직 남아 있는 원우만 (지웠으면 부르지 않는다) */
export function mentionRefsIn(body: string, picks: MentionPick[]): number[] {
  return [...new Set(picks.filter((p) => body.includes(`@${p.name}`)).map((p) => p.ref))]
}

/**
 * 말풍선 글을 보통 글과 "@이름"(부른 원우)으로 나눈다. 긴 이름부터 맞춘다("@김고" 보다 "@김고대").
 * 예: ("@김고대 5분 늦어요", ['김고대']) → [{ mention: '@김고대' }, ' 5분 늦어요']
 */
export function splitMentions(text: string, names: string[]): Array<string | { mention: string }> {
  if (names.length === 0) return [text]
  const tokens = [...new Set(names)].map((n) => `@${n}`).sort((a, b) => b.length - a.length)
  const parts: Array<string | { mention: string }> = []
  let rest = text
  while (rest.length > 0) {
    let at = -1
    let hit = ''
    for (const t of tokens) {
      const i = rest.indexOf(t)
      if (i >= 0 && (at < 0 || i < at)) {
        at = i
        hit = t
      }
    }
    if (at < 0) {
      parts.push(rest)
      break
    }
    if (at > 0) parts.push(rest.slice(0, at))
    parts.push({ mention: hit })
    rest = rest.slice(at + hit.length)
  }
  return parts
}
