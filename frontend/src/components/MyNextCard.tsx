import { Link } from 'react-router'
import { MessagesSquare } from 'lucide-react'
import { useChatRooms } from '../api/queries'
import type { MeetupSummary } from '../api/types'
import { placeLabel } from '../lib/map'
import { myNextMeetup } from '../lib/meetup'
import { formatDayLabel, formatTime } from '../lib/time'
import { buttonClass, cardClass } from './styles'

/**
 * 3교시 목록 맨 위: 수업 끝나고 앱을 열면 가장 먼저 찾는 내 3교시 — 언제 · 어디서 · 톡방을 한 번에
 */
export function MyNextCard({ mine, now }: { mine: MeetupSummary[]; now: Date }) {
  const chats = useChatRooms()
  const m = myNextMeetup(mine, now)
  if (!m) return null
  const unread = chats.data?.rooms.find((r) => r.meetupId === m.id)?.unread ?? 0
  const confirmed = m.status === 'CONFIRMED'
  return (
    <section className={`${cardClass} mb-4 flex items-center gap-3 py-3 pr-2 pl-3.5`} aria-label="곧 모이는 내 3교시">
      <span
        aria-hidden
        className="flex size-12 shrink-0 flex-col items-center justify-center rounded-xl bg-board text-on-board shadow-[inset_0_-2px_0_rgb(0_0_0/0.25)]"
      >
        <span className="text-[11px] font-bold text-on-board-2">{formatDayLabel(m.meetAt, now)}</span>
        <span className="tabular text-[14px] font-extrabold">{formatTime(m.meetAt)}</span>
      </span>
      <div className="min-w-0 flex-1">
        <p className="truncate text-[13px] font-semibold text-ink-3">
          <span className={confirmed ? 'text-ok-ink' : 'text-accent-ink'}>{confirmed ? '성사' : '모집 중'}</span>
          {' · '}
          {placeLabel(m.place)}
        </p>
        <Link
          to={`/meetups/${m.id}`}
          state={{ backLabel: '3교시 목록' }}
          className="block truncate text-[15px] font-extrabold text-ink hover:underline"
        >
          <span className="sr-only">내 3교시 </span>
          {m.title}
        </Link>
      </div>
      <Link to={`/meetups/${m.id}/chat`} className={buttonClass('ok', 'sm', 'relative shrink-0')}>
        <MessagesSquare className="size-4" aria-hidden />
        톡방
        {unread > 0 && (
          <span
            className="tabular absolute -top-1.5 -right-1.5 inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-danger px-1 text-[11px] font-extrabold text-white"
            aria-label={`안 읽은 메시지 ${unread}개`}
          >
            {unread > 99 ? '99+' : unread}
          </span>
        )}
      </Link>
    </section>
  )
}
