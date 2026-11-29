import { useAdminMeetups } from '../../api/queries'
import { MeetupRow } from '../../components/MeetupRow'
import { EmptyState, ErrorState, Spinner } from '../../components/ui'
import { cardClass } from '../../components/styles'
import { useNow } from '../../lib/hooks'
import { useIsOwner } from './common'

// ---------------- 3교시 ----------------

export function Meetups() {
  const { data, isPending, error, refetch } = useAdminMeetups()
  const isOwner = useIsOwner()
  const now = useNow()
  if (isPending) return <Spinner />
  if (!data) return <ErrorState message={error?.message ?? '불러오지 못했어요'} onRetry={() => refetch()} />
  if (data.length === 0)
    return (
      <div className={cardClass}>
        <EmptyState title="아직 3교시가 없어요" />
      </div>
    )
  return (
    <div className="flex flex-col gap-3">
      <p className="px-1 text-sm text-ink-3">
        {isOwner ? '모든 학교 · 무산·취소 포함 · 실명' : '우리 학교 · 무산·취소 포함 · 이름은 가려져요'}
      </p>
      <div className={`${cardClass} divide-y divide-line overflow-hidden`}>
        {data.map((m) => (
          <MeetupRow key={m.id} meetup={m} now={now} showDate />
        ))}
      </div>
    </div>
  )
}
