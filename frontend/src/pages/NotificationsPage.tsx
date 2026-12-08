import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import {
  AlarmClock,
  Bell,
  CalendarClock,
  Globe2,
  Hourglass,
  Megaphone,
  PartyPopper,
  ReceiptText,
  TrainFront,
  Users,
  Armchair,
  Flag,
  MessageCircle,
  Camera,
  Hand,
  HeartHandshake,
  MessageCircleQuestion,
  Repeat,
  Settings,
  type LucideIcon,
} from 'lucide-react'
import { useNotifications, useReadAllNotifications, useReadEverything, useUnreadNotifications } from '../api/queries'
import type { NotificationCategory, PushType } from '../api/types'
import { EmptyState, ErrorState, Spinner } from '../components/ui'
import { cardClass } from '../components/styles'
import { useNow } from '../lib/hooks'
import { formatRelative } from '../lib/time'

const ICON: Record<PushType, LucideIcon> = {
  JOIN: Users, // 참여 · 나감
  REACHED: PartyPopper,
  DEADLINE: Hourglass,
  REMINDER: AlarmClock,
  CHANGED: CalendarClock,
  SPOT: Armchair,
  SETTLE: ReceiptText,
  SCHOOL: TrainFront,
  FEDERATION: Globe2,
  NOTICE: Megaphone,
  REPORT: Flag,
  CHAT: MessageCircle,
  MEMORY: Camera,
  MET: HeartHandshake,
  HAND: Hand,
  SERIES: Repeat,
  QUESTION: MessageCircleQuestion,
}

/** 알림 종류 → 탭 (서버 PushType.category 와 같게) */
const CATEGORY: Record<PushType, NotificationCategory> = {
  JOIN: 'MEETUP',
  REACHED: 'MEETUP',
  DEADLINE: 'MEETUP',
  REMINDER: 'MEETUP',
  CHANGED: 'MEETUP',
  SPOT: 'MEETUP',
  SETTLE: 'MEETUP',
  MEMORY: 'MEETUP',
  SERIES: 'MEETUP',
  QUESTION: 'MEETUP',
  CHAT: 'CHAT',
  SCHOOL: 'NEWS',
  FEDERATION: 'NEWS',
  NOTICE: 'NEWS',
  REPORT: 'NEWS',
  MET: 'NEWS',
  HAND: 'NEWS',
}

type Tab = 'ALL' | NotificationCategory
const TABS: Array<{ value: Tab; label: string }> = [
  { value: 'ALL', label: '전체' },
  { value: 'MEETUP', label: '3교시' },
  { value: 'CHAT', label: '톡' },
  { value: 'NEWS', label: '소식' },
]

/**
 * 알림함: 내 3교시·참여한 3교시 소식. 열면 모두 읽음이 되고(종 숫자가 사라진다),
 * 이번에 처음 본 알림은 보는 동안 강조해 둔다. 한 줄을 누르면 바로 그 화면으로
 */
export function NotificationsPage() {
  const { data, isPending, isError, error, refetch, dataUpdatedAt, isFetching } = useNotifications()
  const { mutate: readAll } = useReadAllNotifications()
  const readEverything = useReadEverything()
  const [tab, setTab] = useState<Tab>('ALL')
  const { data: unread = 0 } = useUnreadNotifications(true)
  const now = useNow(60_000)
  const marked = useRef(0)
  /** 읽음 처리가 끝난 목록 (그 뒤에 종 숫자가 생기면 새로 온 알림이다) */
  const [readUpTo, setReadUpTo] = useState(0)

  // 불러올 때마다(새 알림이 와서 다시 불러와도) 안 읽은 게 있으면, 받은 목록의 가장 최근 알림까지만 읽음
  useEffect(() => {
    if (!data || data.unreadCount === 0 || data.items.length === 0 || marked.current === dataUpdatedAt) return
    marked.current = dataUpdatedAt
    readAll(data.items[0].createdAt, { onSuccess: () => setReadUpTo(dataUpdatedAt) })
  }, [data, dataUpdatedAt, readAll])

  // 보고 있는 동안 새 알림이 오면(종 숫자가 다시 생기면) 목록을 다시 불러와 맨 위에 보여 준다
  useEffect(() => {
    const settled = data && (data.unreadCount === 0 || readUpTo === dataUpdatedAt)
    if (unread > 0 && settled && !isFetching) void refetch()
  }, [unread, data, readUpTo, dataUpdatedAt, isFetching, refetch])

  // 열면 3교시 · 소식은 읽음이 되고 톡만 남는다 (톡은 톡방에 들어가거나 모두 읽음)
  const chatUnread = data?.unreadByCategory?.CHAT ?? 0
  const items = (data?.items ?? []).filter((n) => tab === 'ALL' || (CATEGORY[n.type] ?? 'MEETUP') === tab)

  return (
    <div>
      <div className="mb-4 flex items-end justify-between gap-3">
        <div className="min-w-0">
          <h1 className="text-[28px] leading-tight font-extrabold tracking-[-0.03em] text-ink">알림</h1>
          <p className="mt-1 text-[15px] text-ink-2">내 3교시 소식과 톡이 30일 동안 모여요.</p>
        </div>
        <div className="flex shrink-0 items-center gap-1">
          {chatUnread > 0 && (
            <button
              type="button"
              onClick={() => readEverything.mutate()}
              disabled={readEverything.isPending}
              className="hit shrink-0 rounded-lg px-2 py-1 text-sm font-bold text-accent-ink disabled:opacity-60"
            >
              모두 읽음
            </button>
          )}
          {/* 어떤 알림을 폰으로 받을지는 내 정보의 알림 칸에서 고른다 */}
          <Link
            to="/me#push-settings"
            aria-label="알림 설정"
            title="알림 설정"
            className="hit flex size-10 items-center justify-center rounded-lg text-ink-2 hover:bg-surface-2 hover:text-ink"
          >
            <Settings className="size-5" aria-hidden />
          </Link>
        </div>
      </div>

      <div role="tablist" aria-label="알림 종류" className="mb-4 flex gap-1.5">
        {TABS.map((t) => {
          const on = tab === t.value
          const count = t.value === 'CHAT' ? chatUnread : 0
          return (
            <button
              key={t.value}
              type="button"
              role="tab"
              aria-selected={on}
              onClick={() => setTab(t.value)}
              className={`inline-flex h-9 items-center gap-1 rounded-full px-3.5 text-sm font-bold transition-colors ${
                on ? 'bg-ink text-bg' : 'bg-surface-2 text-ink-2 hover:text-ink'
              }`}
            >
              {t.label}
              {count > 0 && (
                <span className="tabular min-w-5 rounded-full bg-accent px-1.5 text-center text-[11px] leading-5 text-on-accent">
                  {count > 99 ? '99+' : count}
                </span>
              )}
            </button>
          )
        })}
      </div>

      {isPending ? (
        <Spinner />
      ) : isError ? (
        <ErrorState message={error.message} onRetry={() => refetch()} />
      ) : items.length === 0 ? (
        <div className={cardClass}>
          <EmptyState
            title={tab === 'CHAT' ? '아직 톡 알림이 없어요' : '아직 알림이 없어요'}
            body={
              tab === 'CHAT'
                ? '참여한 3교시 톡방에 새 메시지가 오면 톡방마다 한 줄로 모여요.'
                : '내 3교시에 누가 참여하거나, 참여한 3교시가 성사되면 여기 알려 드려요.'
            }
            action={
              <Link to="/me#push-settings" className="text-sm font-semibold text-accent-ink underline underline-offset-4">
                폰으로 받을 알림 고르기
              </Link>
            }
          />
        </div>
      ) : (
        <ul className={`${cardClass} divide-y divide-line overflow-hidden`}>
          {items.map((n) => {
            const Icon = ICON[n.type] ?? Bell
            const fresh = !n.read
            return (
              <li
                key={n.id}
                className={`relative flex gap-3.5 px-4 py-4 transition-colors focus-within:bg-surface-2 hover:bg-surface-2/70 sm:px-5 ${
                  fresh ? 'bg-accent-soft/45' : ''
                }`}
              >
                <span
                  className={`flex size-10 shrink-0 items-center justify-center rounded-xl ${
                    fresh ? 'bg-accent text-on-accent' : 'bg-surface-2 text-ink-2'
                  }`}
                >
                  <Icon className="size-5" aria-hidden />
                </span>
                <div className="min-w-0 flex-1">
                  <div className="flex items-baseline gap-2">
                    <h2 className="min-w-0 flex-1 truncate text-[15px] font-bold text-ink">
                      <Link
                        to={n.path}
                        state={{ backLabel: '알림' }}
                        className="outline-none after:absolute after:inset-0 after:content-[''] focus-visible:underline"
                      >
                        {fresh && <span className="sr-only">새 알림, </span>}
                        {n.title}
                      </Link>
                    </h2>
                    <time dateTime={n.createdAt} className="shrink-0 text-[13px] text-ink-3">
                      {formatRelative(n.createdAt, now)}
                    </time>
                  </div>
                  <p className={`mt-0.5 text-[15px] leading-snug ${fresh ? 'font-semibold text-ink' : 'text-ink-2'}`}>
                    {n.body}
                  </p>
                </div>
              </li>
            )
          })}
        </ul>
      )}
    </div>
  )
}
