import { useState } from 'react'
import { ADMIN_PAGE, useAdminMeetups } from '../../api/queries'
import { MeetupRow } from '../../components/MeetupRow'
import { Button, EmptyState, ErrorState, Spinner } from '../../components/ui'
import { cardClass, inputClass } from '../../components/styles'
import { useDebounced, useNow } from '../../lib/hooks'
import { useIsOwner } from './common'

// ---------------- 3교시 ----------------

/** 최근 3교시 (200개씩 더 불러온다). 찾기는 제목 · 장소로 서버에서 — 오래된 3교시도 찾을 수 있게 */
export function Meetups() {
  const [limit, setLimit] = useState(ADMIN_PAGE)
  const [q, setQ] = useState('')
  const query = useDebounced(q.trim(), 300)
  const { data, isPending, isFetching, error, refetch } = useAdminMeetups(limit, query)
  const isOwner = useIsOwner()
  const now = useNow()

  return (
    <div className="flex flex-col gap-3">
      <input
        type="search"
        aria-label="3교시 찾기"
        placeholder="제목, 장소로 찾기"
        className={inputClass}
        value={q}
        onChange={(e) => {
          setQ(e.target.value)
          setLimit(ADMIN_PAGE) // 새로 찾으면 처음 200개부터
        }}
      />
      {isPending ? (
        <Spinner />
      ) : !data ? (
        <ErrorState message={error?.message ?? '불러오지 못했어요'} onRetry={() => refetch()} />
      ) : data.length === 0 ? (
        <div className={cardClass}>
          <EmptyState title={query ? `'${query}'에 맞는 3교시가 없어요` : '아직 3교시가 없어요'} />
        </div>
      ) : (
        <>
          <p className="px-1 text-sm text-ink-3">
            {isOwner ? '모든 학교 · 무산·취소 포함 · 실명' : '우리 학교 · 무산·취소 포함 · 이름은 가려져요'}
            {' · '}
            {query ? `찾은 3교시 ${data.length}개` : `최근 ${data.length}개`}
          </p>
          <div className={`${cardClass} divide-y divide-line overflow-hidden`}>
            {data.map((m) => (
              <MeetupRow key={m.id} meetup={m} now={now} showDate />
            ))}
          </div>
          {data.length >= limit && (
            <Button
              variant="secondary"
              loading={isFetching}
              onClick={() => setLimit((n) => n + ADMIN_PAGE)}
              className="self-center"
            >
              더 보기
            </Button>
          )}
        </>
      )}
    </div>
  )
}
