import { useState } from 'react'
import { Link } from 'react-router'
import { Share2 } from 'lucide-react'
import { useRecap } from '../api/queries'
import type { Recap, RecapCount } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { BackButton } from '../components/BackButton'
import { Button, EmptyState, ErrorState, Spinner } from '../components/ui'
import { buttonClass, cardClass, chipClass } from '../components/styles'
import { useToast } from '../components/toastContext'
import { serviceTagline } from '../lib/credit'
import { CATEGORY } from '../lib/meetup'
import { savePhotoFile } from '../lib/native'
import { daysSince, drawRecapCard, weekdayLabel } from '../lib/recap'
import { formatDate } from '../lib/time'
import { useServiceName } from '../lib/useServiceName'

/** 내 3교시 돌아보기: 지금까지 · 학기별로 몇 번 모였고 누구와 어디서 모였는지 */
export function RecapPage() {
  const [period, setPeriod] = useState('all')
  const recap = useRecap(period)
  const data = recap.data

  return (
    <div className="max-w-2xl">
      {/* 내 정보에서 들어오는 화면 — 하단 메뉴에 없어서 돌아갈 길을 둔다 */}
      <BackButton fallback="/me" fallbackLabel="내 정보" className="mb-3" />
      <div className="mb-6">
        <h1 className="text-[28px] leading-tight font-extrabold tracking-[-0.03em] text-ink">내 3교시 돌아보기</h1>
        <p className="mt-1 text-[15px] text-ink-2">실제로 모인 3교시만 세요. 빠진 날과 안 모인 날은 빼요.</p>
      </div>

      {recap.isPending ? (
        <Spinner />
      ) : recap.isError ? (
        <ErrorState message={recap.error.message} onRetry={() => recap.refetch()} />
      ) : (
        <>
          {data!.periods.length > 1 && (
            <div role="group" aria-label="기간" className="-mx-1 mb-4 flex gap-2 overflow-x-auto px-1 pb-1">
              {data!.periods.map((p) => (
                <button
                  key={p.key}
                  type="button"
                  aria-pressed={p.key === period}
                  className={chipClass(p.key === period)}
                  onClick={() => setPeriod(p.key)}
                >
                  {p.label}
                </button>
              ))}
            </div>
          )}
          {data!.meetups === 0 ? (
            <div className={cardClass}>
              <EmptyState
                title={period === 'all' ? '아직 함께한 3교시가 없어요' : '이 학기에는 모인 3교시가 없어요'}
                body="3교시가 성사돼서 모이고 나면 여기 쌓여요."
                action={
                  <Link to="/" className={buttonClass('primary', 'md')}>
                    3교시 둘러보기
                  </Link>
                }
              />
            </div>
          ) : (
            <RecapBody recap={data!} />
          )}
        </>
      )}
    </div>
  )
}

function RecapBody({ recap }: { recap: Recap }) {
  const category = recap.topCategory ? CATEGORY[recap.topCategory] : null
  const weekday = weekdayLabel(recap.topWeekday)
  return (
    <div className="flex flex-col gap-4">
      <section className="rounded-2xl bg-board px-6 pt-6 pb-5 text-on-board">
        <h2 className="text-[15px] font-semibold text-on-board-2">함께한 3교시</h2>
        <p className="mt-1 flex items-baseline gap-1 font-black tracking-[-0.04em]">
          <span className="text-[64px] leading-none tabular-nums">{recap.meetups}</span>
          <span className="text-[28px] text-accent">번</span>
        </p>
        {recap.firstMetAt && (
          <p className="mt-3 text-sm text-on-board-2">
            첫 3교시 {formatDate(recap.firstMetAt)}
            {daysSince(recap.firstMetAt) > 0 && ` · ${daysSince(recap.firstMetAt)}일 전`}
          </p>
        )}
        <dl className="mt-5 grid grid-cols-3 border-t border-board-line pt-4">
          <Stat label="연 3교시" value={`${recap.hosted}번`} />
          <Stat label="함께한 원우" value={`${recap.people}명`} />
          <Stat label="가 본 가게" value={`${recap.places}곳`} />
        </dl>
      </section>

      {(weekday || category) && (
        <dl className="grid grid-cols-2 gap-3">
          {weekday && (
            <div className={`${cardClass} px-5 py-4`}>
              <dt className="text-sm text-ink-3">많이 모인 요일</dt>
              <dd className="mt-1 text-lg font-extrabold text-ink">{weekday}</dd>
            </div>
          )}
          {category && (
            <div className={`${cardClass} px-5 py-4`}>
              <dt className="text-sm text-ink-3">많이 마신 것</dt>
              <dd className="mt-1 flex items-center gap-2 text-lg font-extrabold text-ink">
                <span
                  className="flex size-6 shrink-0 items-center justify-center rounded-full"
                  style={{ background: category.color, color: category.ink }}
                >
                  <category.Icon className="size-3.5" aria-hidden />
                </span>
                <span className="min-w-0 truncate">{category.label}</span>
              </dd>
            </div>
          )}
        </dl>
      )}

      {recap.topPeople.length > 0 && (
        <TopList
          title="자주 함께한 원우"
          note="나만 보여요. 공유 이미지에는 들어가지 않아요."
          items={recap.topPeople}
        />
      )}
      {recap.topPlaces.length > 0 && <TopList title="자주 간 가게" items={recap.topPlaces} />}

      <ShareButton recap={recap} />
    </div>
  )
}

function Stat({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-0">
      <dt className="truncate text-[13px] text-on-board-2">{label}</dt>
      <dd className="mt-0.5 text-xl font-extrabold tabular-nums">{value}</dd>
    </div>
  )
}

function TopList({ title, note, items }: { title: string; note?: string; items: RecapCount[] }) {
  return (
    <section className={`${cardClass} px-5 py-4`}>
      <h2 className="font-bold text-ink">{title}</h2>
      {note && <p className="mt-0.5 text-sm text-ink-3">{note}</p>}
      <ol className="mt-3 flex flex-col gap-2.5">
        {items.map((it, i) => (
          <li key={it.name} className="flex items-center gap-3">
            <span className="w-4 shrink-0 text-center font-extrabold text-accent-ink tabular-nums">{i + 1}</span>
            <span className="min-w-0 flex-1 truncate text-[15px] font-semibold text-ink">{it.name}</span>
            <span className="shrink-0 text-sm text-ink-3 tabular-nums">{it.count}번</span>
          </li>
        ))}
      </ol>
    </section>
  )
}

function ShareButton({ recap }: { recap: Recap }) {
  const toast = useToast()
  const serviceName = useServiceName()
  const { member } = useAuth()
  const [busy, setBusy] = useState(false)

  async function share() {
    setBusy(true)
    try {
      const blob = await drawRecapCard(recap, { serviceName, tagline: serviceTagline(member?.school) })
      const result = await savePhotoFile(blob, `anam3-recap-${recap.period}.png`)
      if (result === 'saved') toast.show('사진 앱에 저장했어요')
      else if (result === 'downloaded') toast.show('이미지를 내려받았어요')
    } catch (e) {
      toast.show(e instanceof Error && e.message ? e.message : '이미지를 만들지 못했어요', 'error')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="flex flex-col items-center gap-2 pt-2">
      <Button variant="secondary" size="lg" className="w-full" loading={busy} onClick={share}>
        <Share2 className="size-4" aria-hidden />
        이미지로 저장 · 공유
      </Button>
      <p className="text-center text-sm text-ink-3">숫자와 가게만 담겨요.</p>
    </div>
  )
}
