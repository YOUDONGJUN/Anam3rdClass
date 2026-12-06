import { calendarParts, formatDaysAway, formatSpokenTime, formatTime } from '../lib/time'
import { DepartureBoard } from './DepartureBoard'

/**
 * 언제 모이는지 한눈에: 왼쪽 달력 한 장(날짜) + 오른쪽 안내판(시각) + "밤 9시 30분 · 내일".
 * 날짜와 시각이 똑같이 크게 보이게 (시각만 판으로 크면 날짜를 놓친다)
 */
export function WhenBlock({ at, now, past = false }: { at: string; now: Date; past?: boolean }) {
  const cal = calendarParts(at)
  const time = formatTime(at)
  const spoken = formatSpokenTime(at)
  const away = formatDaysAway(at, now)
  const badge = past
    ? 'bg-surface-2 text-ink-3'
    : away.soon
      ? 'bg-accent text-on-accent'
      : 'bg-accent-soft text-accent-ink'
  return (
    <div className={`flex items-center gap-4 ${past ? 'opacity-70' : ''}`}>
      <p className="sr-only">
        {cal.month} {cal.day}일 {cal.weekday} {spoken} ({away.label})
      </p>
      <div
        aria-hidden
        className="w-[86px] shrink-0 overflow-hidden rounded-[14px] border-[1.5px] border-ink bg-surface text-center shadow-[0_3px_0_var(--ink)]"
      >
        <p className="bg-accent pt-[7px] pb-1.5 text-[14px] leading-none font-extrabold text-on-accent">{cal.month}</p>
        <p className="tabular pt-[7px] text-[46px] leading-none font-black tracking-[-0.03em] text-ink">{cal.day}</p>
        <p className="pt-1 pb-2 text-[14px] font-extrabold text-ink-2">{cal.weekday}</p>
      </div>
      <div aria-hidden className="flex min-w-0 flex-col gap-[7px]">
        <DepartureBoard time={time} />
        <p className="flex flex-wrap items-center gap-x-[7px] gap-y-1">
          <span className="text-[15px] font-bold whitespace-nowrap text-ink-2">{spoken}</span>
          <span
            className={`inline-flex h-6 items-center rounded-lg px-2 text-[13px] font-extrabold whitespace-nowrap ${badge}`}
          >
            {away.label}
          </span>
        </p>
      </div>
    </div>
  )
}
