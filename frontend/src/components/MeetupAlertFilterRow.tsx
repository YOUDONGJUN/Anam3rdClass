import { useState } from 'react'
import { SlidersHorizontal } from 'lucide-react'
import { useMeetupAlertFilter, useSaveMeetupAlertFilter } from '../api/queries'
import type { MeetupAlertFilter } from '../api/types'
import {
  ALERT_DAYS,
  ALERT_TIMES,
  MAX_ALERT_REGIONS,
  alertFilterSummary,
  isAllMeetups,
  normalizeAlertFilter,
} from '../lib/alertFilter'
import { BottomSheet } from './BottomSheet'
import { SheetSection } from './FeedControls'
import { Button } from './ui'
import { chipClass } from './styles'
import { useToast } from './toastContext'

const toggle = <T,>(arr: readonly T[], v: T) => (arr.includes(v) ? arr.filter((x) => x !== v) : [...arr, v])

/** 알림 설정의 "원하는 3교시만": 새 3교시 알림(우리 학교 · 연합)을 요일 · 시간대 · 지역으로 거른다 */
export function MeetupAlertFilterRow() {
  const { data } = useMeetupAlertFilter(true)
  const [draft, setDraft] = useState<MeetupAlertFilter | null>(null)
  if (!data) return null
  const all = isAllMeetups(data)

  return (
    <div className="flex min-h-14 items-center justify-between gap-4 py-2.5">
      <span className="min-w-0">
        <span className="block text-[15px] font-semibold text-ink">원하는 3교시만</span>
        <span className={`block text-[13px] leading-snug ${all ? 'text-ink-3' : 'font-semibold text-accent-ink'}`}>
          {all ? '새 3교시 알림을 요일 · 시간대 · 지역으로 골라 받아요' : alertFilterSummary(data)}
        </span>
      </span>
      <Button
        variant="secondary"
        size="sm"
        className="shrink-0"
        onClick={() => setDraft({ days: data.days, times: data.times, regions: data.regions })}
      >
        <SlidersHorizontal className="size-4" aria-hidden />
        고르기
      </Button>
      {draft && (
        <AlertFilterSheet
          initial={draft}
          options={data.regionOptions}
          onClose={() => setDraft(null)}
        />
      )}
    </div>
  )
}

function AlertFilterSheet({
  initial,
  options,
  onClose,
}: {
  initial: MeetupAlertFilter
  options: ReadonlyArray<{ region: string; count: number }>
  onClose: () => void
}) {
  const [value, setValue] = useState(initial)
  const save = useSaveMeetupAlertFilter()
  const toast = useToast()
  const set = (patch: Partial<MeetupAlertFilter>) => setValue((v) => ({ ...v, ...patch }))
  // 고른 지역이 칸에 없으면 (3교시가 오래 안 열림) 그래도 보여 준다
  const regions = [
    ...options,
    ...value.regions.filter((r) => !options.some((o) => o.region === r)).map((region) => ({ region, count: 0 })),
  ]
  const regionsFull = value.regions.length >= MAX_ALERT_REGIONS

  function submit() {
    const next = normalizeAlertFilter(value)
    save.mutate(next, {
      onSuccess: () => {
        toast.show(isAllMeetups(next) ? '새 3교시를 모두 알려 드릴게요' : '고른 3교시만 알려 드릴게요')
        onClose()
      },
      onError: (e) => toast.show(e.message, 'error'),
    })
  }

  return (
    <BottomSheet
      title="원하는 3교시만 알림"
      onClose={onClose}
      footer={
        <div className="flex gap-2">
          <Button
            variant="secondary"
            className="shrink-0"
            onClick={() => setValue({ days: [], times: [], regions: [] })}
            disabled={isAllMeetups(value)}
          >
            초기화
          </Button>
          <Button className="flex-1" onClick={submit} loading={save.isPending}>
            저장
          </Button>
        </div>
      }
    >
      <div className="flex flex-col gap-5">
        <p className="text-sm leading-relaxed break-keep text-ink-2">
          고른 3교시만 &lsquo;새 3교시&rsquo; 알림으로 보내요. 안 고른 칸은 모두 받아요. 함께했던 원우의 3교시와 알림함은 거르지
          않아요.
        </p>
        <SheetSection title="요일" note="새벽 0~6시에 모이는 3교시는 전날 밤으로 쳐요">
          {/* 좁은 폰에서도 한 줄에 일곱 날 */}
          <div className="grid w-full grid-cols-7 gap-1.5">
            {ALERT_DAYS.map((d) => {
              const active = value.days.includes(d.value)
              return (
                <button
                  key={d.value}
                  type="button"
                  aria-pressed={active}
                  className={`${chipClass(active)} justify-center`}
                  onClick={() => set({ days: toggle(value.days, d.value) })}
                >
                  {d.label}
                </button>
              )
            })}
          </div>
        </SheetSection>
        <SheetSection title="시간대">
          {ALERT_TIMES.map((t) => {
            const active = value.times.includes(t.value)
            return (
              <button
                key={t.value}
                type="button"
                aria-pressed={active}
                className={chipClass(active)}
                onClick={() => set({ times: toggle(value.times, t.value) })}
              >
                {t.label}
                <span className={`tabular text-xs ${active ? 'opacity-80' : 'text-ink-3'}`}>{t.hint}</span>
              </button>
            )
          })}
        </SheetSection>
        <SheetSection
          title="지역"
          note={
            regions.length === 0
              ? '아직 지역을 아는 3교시가 없어요'
              : regionsFull
                ? `지역은 ${MAX_ALERT_REGIONS}곳까지 고를 수 있어요`
                : '장소를 검색해서 고르지 않은 3교시는 지역을 몰라서 그대로 알려 드려요'
          }
        >
          {regions.map(({ region, count }) => {
            const active = value.regions.includes(region)
            return (
              <button
                key={region}
                type="button"
                aria-pressed={active}
                className={`${chipClass(active)} disabled:opacity-40`}
                disabled={!active && regionsFull}
                onClick={() => set({ regions: toggle(value.regions, region) })}
              >
                {region}
                {count > 0 && <span className={`tabular text-xs ${active ? 'opacity-80' : 'text-ink-3'}`}>{count}</span>}
              </button>
            )
          })}
        </SheetSection>
      </div>
    </BottomSheet>
  )
}
