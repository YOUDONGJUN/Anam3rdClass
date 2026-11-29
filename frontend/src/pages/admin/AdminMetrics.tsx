import { useState } from 'react'
import { useAdminMetrics } from '../../api/queries'
import type { AdminMetrics, MetricsWeek } from '../../api/types'
import { ErrorState, Spinner } from '../../components/ui'
import { cardClass } from '../../components/styles'

type Measure = Exclude<keyof MetricsWeek, 'weekStart'>

const CHARTS: Array<{ key: Measure; title: string; unit: string }> = [
  { key: 'activeMembers', title: '활동한 원우', unit: '명' },
  { key: 'opened', title: '열린 3교시', unit: '개' },
  { key: 'gathered', title: '모인 3교시', unit: '개' },
  { key: 'joins', title: '참여', unit: '번' },
  { key: 'chats', title: '톡', unit: '개' },
  { key: 'signups', title: '새 가입', unit: '명' },
]

/** "2026-11-23" → "11/23" */
function weekLabel(day: string) {
  const [, m, d] = day.split('-')
  return `${Number(m)}/${Number(d)}`
}

function StatTile({ label, value, note }: { label: string; value: string; note?: string }) {
  return (
    <div className={`${cardClass} flex min-w-0 flex-col gap-0.5 px-4 py-3.5`}>
      <span className="truncate text-[13px] font-semibold text-ink-3">{label}</span>
      <span className="tabular text-[26px] leading-tight font-extrabold tracking-[-0.02em] text-ink">{value}</span>
      {note && <span className="truncate text-[12px] text-ink-3">{note}</span>}
    </div>
  )
}

/** 한 지표의 8주 막대. 막대에 손을 대면(누르면) 그 주 값이 보이고, 이번 주 값은 늘 붙어 있다 */
function WeekBars({ weeks, measure, title, unit }: { weeks: MetricsWeek[]; measure: Measure; title: string; unit: string }) {
  const [hover, setHover] = useState<number | null>(null)
  const values = weeks.map((w) => w[measure])
  const max = Math.max(1, ...values)
  const shown = hover ?? weeks.length - 1
  return (
    <figure className={`${cardClass} flex min-w-0 flex-col gap-3 px-4 py-4`}>
      <figcaption className="flex items-baseline justify-between gap-2">
        <span className="truncate text-[14px] font-bold text-ink">{title}</span>
        <span className="tabular shrink-0 text-[13px] text-ink-2">
          {hover === null ? '이번 주' : `${weekLabel(weeks[shown].weekStart)} 주`}{' '}
          <b className="font-bold text-ink">
            {values[shown].toLocaleString()}
            {unit}
          </b>
        </span>
      </figcaption>
      <div
        className="relative flex h-24 items-end gap-0.5 border-b border-line"
        onMouseLeave={() => setHover(null)}
        role="list"
        aria-label={`${title} 최근 ${weeks.length}주`}
      >
        {weeks.map((w, i) => {
          const v = values[i]
          const h = v === 0 ? 0 : Math.max(4, Math.round((v / max) * 96))
          const active = shown === i
          return (
            <button
              key={w.weekStart}
              type="button"
              role="listitem"
              aria-label={`${weekLabel(w.weekStart)} 주 ${v}${unit}`}
              onMouseEnter={() => setHover(i)}
              onFocus={() => setHover(i)}
              onBlur={() => setHover(null)}
              onClick={() => setHover(i)}
              className="group flex h-full min-w-0 flex-1 items-end justify-center outline-none"
            >
              <span
                className={`block w-full max-w-7 rounded-t-[4px] transition-opacity ${
                  active ? 'bg-accent' : 'bg-accent opacity-45 group-hover:opacity-80'
                } group-focus-visible:ring-2 group-focus-visible:ring-ink`}
                style={{ height: `${h}px` }}
              />
            </button>
          )
        })}
      </div>
      <div className="tabular flex justify-between text-[11px] text-ink-3" aria-hidden>
        <span>{weekLabel(weeks[0].weekStart)}</span>
        <span>이번 주</span>
      </div>
    </figure>
  )
}

function WeeksTable({ data }: { data: AdminMetrics }) {
  return (
    <details className={`${cardClass} min-w-0 px-4 py-3`}>
      <summary className="hit cursor-pointer text-[14px] font-semibold text-ink-2">표로 보기</summary>
      <div className="mt-3 max-w-full overflow-x-auto">
        <table className="tabular w-full min-w-[30rem] text-right text-[13px]">
          <thead className="text-ink-3">
            <tr>
              <th className="py-1.5 pr-2 text-left font-semibold">주</th>
              {CHARTS.map((c) => (
                <th key={c.key} className="px-1.5 py-1.5 font-semibold whitespace-nowrap">
                  {c.title}
                </th>
              ))}
              <th className="py-1.5 pl-1.5 font-semibold">무산</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line text-ink">
            {data.weeks.map((w) => (
              <tr key={w.weekStart}>
                <td className="py-1.5 pr-2 text-left text-ink-2">{weekLabel(w.weekStart)}</td>
                {CHARTS.map((c) => (
                  <td key={c.key} className="px-1.5 py-1.5">
                    {w[c.key].toLocaleString()}
                  </td>
                ))}
                <td className="py-1.5 pl-1.5">{w.failed}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </details>
  )
}

/** 운영 지표 (대학원장): 최근 8주 흐름 · 학교별 최근 4주. 모두 수만 (누구인지는 없다) */
export function MetricsPanel() {
  const metrics = useAdminMetrics()
  if (metrics.isPending) return <Spinner />
  if (metrics.isError) return <ErrorState message={metrics.error.message} onRetry={() => void metrics.refetch()} />
  const d = metrics.data
  const thisWeek = d.weeks[d.weeks.length - 1]
  const rate = d.gatherRate === null ? '—' : `${Math.round(d.gatherRate * 100)}%`
  return (
    <section className="flex flex-col gap-4" aria-labelledby="metrics-title">
      <div>
        <h2 id="metrics-title" className="text-[19px] font-extrabold tracking-[-0.02em] text-ink">
          운영 지표
        </h2>
        <p className="mt-0.5 text-[13px] text-ink-3">한 주는 월요일부터 · 한국 시간 · 모두 수만 보여요</p>
      </div>
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatTile label="이번 주 활동한 원우" value={`${thisWeek.activeMembers}명`} note={`원우 ${d.totalMembers}명 중`} />
        <StatTile label="최근 4주 성사율" value={rate} note="모인 ÷ (모인 + 무산)" />
        <StatTile label="이번 주 열린 3교시" value={`${thisWeek.opened}개`} note={`모인 ${thisWeek.gathered}개`} />
        <StatTile label="이번 주 새 가입" value={`${thisWeek.signups}명`} />
      </div>
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3">
        {CHARTS.map((c) => (
          <WeekBars key={c.key} weeks={d.weeks} measure={c.key} title={c.title} unit={c.unit} />
        ))}
      </div>
      <WeeksTable data={d} />
      <div className={`${cardClass} min-w-0 px-4 py-4`}>
        <h3 className="text-[14px] font-bold text-ink">학교별 · 최근 4주</h3>
        <div className="mt-2 max-w-full overflow-x-auto">
          <table className="tabular w-full min-w-[18rem] text-right text-[13px]">
            <thead className="text-ink-3">
              <tr>
                <th className="py-1.5 pr-2 text-left font-semibold">학교</th>
                <th className="px-1.5 py-1.5 font-semibold">원우</th>
                <th className="px-1.5 py-1.5 font-semibold">활동</th>
                <th className="px-1.5 py-1.5 font-semibold">열림</th>
                <th className="py-1.5 pl-1.5 font-semibold">모임</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line text-ink">
              {d.schools.map((s) => (
                <tr key={s.schoolId}>
                  <td className="py-1.5 pr-2 text-left font-semibold">{s.name}</td>
                  <td className="px-1.5 py-1.5">{s.members}</td>
                  <td className="px-1.5 py-1.5">{s.activeMembers}</td>
                  <td className="px-1.5 py-1.5">{s.opened}</td>
                  <td className="py-1.5 pl-1.5">{s.gathered}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </section>
  )
}
