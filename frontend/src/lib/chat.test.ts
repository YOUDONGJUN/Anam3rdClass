import { describe, expect, it } from 'vitest'
import type { ChatMessage, PersonView } from '../api/types'
import { mergeMessages } from '../api/chat'
import { groupMessages, markDeleted, mentionQuery, mentionRefsIn, nextReaction, noticeText, previewOf, quoteOf, readOnlyText, replyLabel, splitMentions, unreadCount, withReaction } from './chat'
import { pushRecent } from './stickers'

const person = (name: string, ref: number | null): PersonView => ({
  name,
  cohortLabel: '61기',
  departmentLabel: null,
  school: { id: 1, code: 'KU', name: '고려대학교', shortName: '고려대' },
  me: false,
  host: false,
  owner: false,
  masked: false,
  ref,
  crowns: [],
  withdrawn: false,
})

let seq = 0
const msg = (who: string, at: string, extra: Partial<ChatMessage> = {}): ChatMessage => ({
  id: ++seq,
  kind: 'TEXT',
  sender: person(who, who === '나' ? null : who.length),
  mine: who === '나',
  body: '안녕',
  sticker: null,
  photos: [],
  deleted: false,
  hidden: false,
  createdAt: at,
  reply: null,
  reactions: [],
  ...extra,
})

describe('톡방 메시지 묶기', () => {
  it('같은 사람이 3분 안에 이어 보내면 이름은 처음에만, 시각은 끝에만', () => {
    const rows = groupMessages([
      msg('김고대', '2026-03-02T13:00:00Z'),
      msg('김고대', '2026-03-02T13:01:00Z'),
      msg('김고대', '2026-03-02T13:10:00Z'),
      msg('나', '2026-03-02T13:10:30Z'),
    ])
    expect(rows.map((r) => [r.first, r.last])).toEqual([
      [true, false],
      [false, true],
      [true, true],
      [true, true],
    ])
  })

  it('날이 바뀌면 날짜를 넣고 새로 묶는다 (한국 시간)', () => {
    const rows = groupMessages([
      msg('김고대', '2026-03-02T14:59:00Z'), // 3/2 23:59
      msg('김고대', '2026-03-02T15:00:00Z'), // 3/3 00:00
    ])
    expect(rows[0].dayBreak).toBe('3월 2일 (월)')
    expect(rows[1].dayBreak).toBe('3월 3일 (화)')
    expect(rows[1].first).toBe(true)
    expect(rows[0].last).toBe(true)
  })

  it('미리보기', () => {
    expect(previewOf(msg('김고대', '2026-03-02T13:00:00Z', { deleted: true, body: null }))).toBe('삭제된 메시지예요')
    expect(
      previewOf(
        msg('김고대', '2026-03-02T13:00:00Z', {
          body: null,
          photos: [
            { key: 'a', url: 'u', expired: false },
            { key: 'b', url: 'u', expired: false },
          ],
        }),
      ),
    ).toBe('사진 2장')
    expect(previewOf(msg('김고대', '2026-03-02T13:00:00Z', { body: null, sticker: 'tiger-going' }))).toBe(
      '(이모티콘) 가는 중',
    )
    expect(previewOf(msg('박호랑', '2026-03-02T13:00:00Z', { kind: 'JOIN', body: null }))).toBe('박호랑님이 들어왔어요')
    expect(previewOf(msg('박호랑', '2026-03-02T13:00:00Z', { kind: 'LEAVE', body: null }))).toBe('박호랑님이 나갔어요')
  })

  it('들어옴/나감 줄은 덩어리를 끊는다', () => {
    const rows = groupMessages([
      msg('김고대', '2026-03-02T13:00:00Z'),
      msg('박호랑', '2026-03-02T13:00:10Z', { kind: 'JOIN', body: null }),
      msg('김고대', '2026-03-02T13:00:20Z'),
    ])
    expect(rows[0].last).toBe(true)
    expect(rows[2].first).toBe(true)
  })

  it('안 읽은 사람 수: 그 메시지보다 앞까지만 읽은 원우 수 (안내 줄 · 지운 메시지는 0)', () => {
    const m = msg('나', '2026-03-02T13:00:00Z')
    expect(unreadCount(m, [m.id - 1, m.id, m.id + 3])).toBe(1)
    expect(unreadCount(m, [])).toBe(0)
    expect(unreadCount({ ...m, deleted: true }, [0, 0])).toBe(0)
    expect(unreadCount({ ...m, kind: 'JOIN' }, [0, 0])).toBe(0)
  })

  it('합칠 때 같은 번호는 새것으로, 번호 순으로', () => {
    const a = msg('김고대', '2026-03-02T13:00:00Z')
    const b = msg('김고대', '2026-03-02T13:01:00Z')
    const merged = mergeMessages([b], [a, { ...b, deleted: true }])
    expect(merged.map((m) => m.id)).toEqual([a.id, b.id])
    expect(merged[1].deleted).toBe(true)
  })
})

describe('공감 · 답장', () => {
  it('같은 공감을 다시 누르면 빼고, 다른 것은 바꾼다', () => {
    const m = msg('김고대', '2026-03-02T13:00:00Z', { reactions: [{ reaction: 'HEART', count: 2, mine: true }] })
    expect(nextReaction(m, 'HEART')).toBeNull()
    expect(nextReaction(m, 'LOL')).toBe('LOL')
  })

  it('화면에 먼저 바꿀 때 개수와 내 표시를 맞춘다 (0개는 빠지고, 공감 순서대로)', () => {
    const m = msg('김고대', '2026-03-02T13:00:00Z', {
      reactions: [
        { reaction: 'LIKE', count: 1, mine: false },
        { reaction: 'HEART', count: 1, mine: true },
      ],
    })
    expect(withReaction(m, 'LOL').reactions).toEqual([
      { reaction: 'LIKE', count: 1, mine: false },
      { reaction: 'LOL', count: 1, mine: true },
    ])
    expect(withReaction(m, null).reactions).toEqual([{ reaction: 'LIKE', count: 1, mine: false }])
    expect(withReaction(msg('나', '2026-03-02T13:00:00Z'), 'LIKE').reactions).toEqual([{ reaction: 'LIKE', count: 1, mine: true }])
  })

  it('답장 줄: 원래 메시지 한 줄과 누구에게', () => {
    const theirs = msg('김*대', '2026-03-02T13:00:00Z', { body: '몇 시에 와요?' })
    expect(replyLabel(quoteOf(theirs))).toBe('김*대에게 답장')
    expect(quoteOf(theirs).preview).toBe('몇 시에 와요?')
    expect(replyLabel(quoteOf(msg('나', '2026-03-02T13:00:00Z')))).toBe('나에게 답장')
    expect(quoteOf(msg('김고대', '2026-03-02T13:00:00Z', { body: null, sticker: 'tiger-going' })).preview).toBe('(이모티콘) 가는 중')
  })

  it('지우면 그 메시지와 그것을 인용한 답장의 한 줄이 바뀐다', () => {
    const a = msg('김고대', '2026-03-02T13:00:00Z', { reactions: [{ reaction: 'HEART', count: 1, mine: false }] })
    const b = msg('나', '2026-03-02T13:01:00Z', { reply: { id: a.id, sender: '김고대', mine: false, preview: '안녕' } })
    const [da, db] = markDeleted([a, b], a.id)
    expect(da).toMatchObject({ deleted: true, body: null, reactions: [] })
    expect(db.reply?.preview).toBe('삭제된 메시지예요')
    expect(db.deleted).toBe(false)
  })
})

describe('최근 쓴 이모티콘', () => {
  it('방금 쓴 것이 맨 앞, 같은 것은 하나, 4개까지, 모르는 이름은 뺀다', () => {
    expect(pushRecent([], 'tiger-ok')).toEqual(['tiger-ok'])
    expect(pushRecent(['tiger-ok', 'tiger-bye'], 'tiger-bye')).toEqual(['tiger-bye', 'tiger-ok'])
    expect(pushRecent(['tiger-ok', 'tiger-bye', 'tiger-lol', 'tiger-late'], 'tiger-good')).toEqual([
      'tiger-good',
      'tiger-ok',
      'tiger-bye',
      'tiger-lol',
    ])
    expect(pushRecent(['pepe'], 'tiger-ok')).toEqual(['tiger-ok'])
  })
})

describe('@멘션', () => {
  it('커서 앞의 @검색어를 찾는다', () => {
    expect(mentionQuery('7시 @이안', 6)).toEqual({ start: 3, query: '이안' })
    expect(mentionQuery('@', 1)).toEqual({ start: 0, query: '' })
    expect(mentionQuery('메일 a@b', 6)).toBeNull() // 앞이 띄어쓰기가 아니면 아님
    expect(mentionQuery('@이안암 왔어요', 9)).toBeNull() // 이미 띄어 썼다
    expect(mentionQuery('없음', 2)).toBeNull()
  })

  it('글에 남은 이름만 부른다', () => {
    const picks = [
      { name: '이안암', ref: 2 },
      { name: '김*대', ref: 1 },
    ]
    expect(mentionRefsIn('@이안암 7시요', picks)).toEqual([2])
    expect(mentionRefsIn('@이안암 @김*대', picks)).toEqual([2, 1])
    expect(mentionRefsIn('다 지웠어요', picks)).toEqual([])
  })
})

describe('splitMentions', () => {
  it('부른 원우 "@이름"만 따로 나눈다', () => {
    expect(splitMentions('@김고대 5분 늦어요', ['김고대'])).toEqual([{ mention: '@김고대' }, ' 5분 늦어요'])
    expect(splitMentions('잘 가나유 @유*준', ['유*준'])).toEqual(['잘 가나유 ', { mention: '@유*준' }])
  })

  it('긴 이름부터 맞추고, 부르지 않은 "@"는 그대로 둔다', () => {
    expect(splitMentions('@김고대 @김고 @이안암', ['김고', '김고대'])).toEqual([
      { mention: '@김고대' },
      ' ',
      { mention: '@김고' },
      ' @이안암',
    ])
  })

  it('부른 원우가 없으면 글 그대로', () => {
    expect(splitMentions('메일은 a@b.com', [])).toEqual(['메일은 a@b.com'])
  })
})

describe('정산 요청 줄 · 읽기만 되는 톡방', () => {
  it('정산 요청: 1인 금액을 원 단위로 (내가 요청했으면 이름 없이)', () => {
    expect(noticeText(msg('김고대', '2026-03-02T13:00:00Z', { kind: 'SETTLE', body: '25000' }))).toBe(
      '💸 김고대님이 정산을 요청했어요 · 1인 25,000원',
    )
    expect(noticeText(msg('나', '2026-03-02T13:00:00Z', { kind: 'SETTLE', body: '25000' }))).toBe('💸 정산을 요청했어요 · 1인 25,000원')
    // 금액을 모르면 금액 없이
    expect(noticeText(msg('김고대', '2026-03-02T13:00:00Z', { kind: 'SETTLE', body: null }))).toBe('💸 김고대님이 정산을 요청했어요')
    expect(noticeText(msg('김고대', '2026-03-02T13:00:00Z', { kind: 'SETTLE', body: 'x' }))).toBe('💸 김고대님이 정산을 요청했어요')
  })
  it('연 사람이 바뀐 줄 (넘겨받은 사람이 나면 "내가")', () => {
    expect(noticeText(msg('박호랑', '2026-03-02T13:00:00Z', { kind: 'HOST' }))).toBe('👑 박호랑님이 연 사람이 됐어요')
    expect(noticeText(msg('나', '2026-03-02T13:00:00Z', { kind: 'HOST' }))).toBe('👑 내가 연 사람이 됐어요')
    expect(noticeText(msg('나', '2026-03-02T13:00:00Z', { kind: 'JOIN', body: null }))).toBe('내가 들어왔어요')
  })
  it('글을 못 쓰는 까닭 (서버 CHAT_CLOSED 와 같게)', () => {
    expect(readOnlyText('CANCELED')).toContain('취소된')
    expect(readOnlyText('DONE')).toContain('7일')
    expect(readOnlyText('FAILED')).toContain('모이지 못한')
  })
})
