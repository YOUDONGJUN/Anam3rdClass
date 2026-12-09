import type { AlertDay, AlertTime, MeetupAlertFilter } from '../api/types'

/** 원하는 3교시만 알림: 새 3교시 알림을 요일 · 시간대 · 지역으로 거른다 */

/** 지역은 이만큼까지 (서버와 같다) */
export const MAX_ALERT_REGIONS = 10

export const ALERT_DAYS: ReadonlyArray<{ value: AlertDay; label: string }> = [
  { value: 'MONDAY', label: '월' },
  { value: 'TUESDAY', label: '화' },
  { value: 'WEDNESDAY', label: '수' },
  { value: 'THURSDAY', label: '목' },
  { value: 'FRIDAY', label: '금' },
  { value: 'SATURDAY', label: '토' },
  { value: 'SUNDAY', label: '일' },
]

export const ALERT_TIMES: ReadonlyArray<{ value: AlertTime; label: string; hint: string }> = [
  { value: 'DAY', label: '낮', hint: '6~17시' },
  { value: 'EVENING', label: '저녁', hint: '17~21시' },
  { value: 'NIGHT', label: '밤', hint: '21시~새벽' },
]

const WEEKDAYS: readonly AlertDay[] = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY']
const WEEKEND: readonly AlertDay[] = ['SATURDAY', 'SUNDAY']

const same = <T,>(a: readonly T[], b: readonly T[]) => a.length === b.length && a.every((x) => b.includes(x))

/** "서울 성북구" → "성북구" */
export function regionShort(region: string): string {
  const parts = region.trim().split(/\s+/)
  return parts[parts.length - 1] ?? region
}

/** 다 고른 칸은 안 고른 것과 같다 (모두 받음). 순서도 맞춘다 */
export function normalizeAlertFilter(f: MeetupAlertFilter): MeetupAlertFilter {
  const days = ALERT_DAYS.map((d) => d.value).filter((d) => f.days.includes(d))
  const times = ALERT_TIMES.map((t) => t.value).filter((t) => f.times.includes(t))
  return {
    days: days.length === ALERT_DAYS.length ? [] : days,
    times: times.length === ALERT_TIMES.length ? [] : times,
    regions: [...new Set(f.regions)],
  }
}

export function isAllMeetups(f: MeetupAlertFilter): boolean {
  const n = normalizeAlertFilter(f)
  return n.days.length === 0 && n.times.length === 0 && n.regions.length === 0
}

/** 한 줄 요약: "모든 3교시" · "평일 저녁" · "금·토 밤 · 성북구·종로구" · "성북구 외 2곳" */
export function alertFilterSummary(f: MeetupAlertFilter): string {
  const n = normalizeAlertFilter(f)
  const when: string[] = []
  if (n.days.length > 0) {
    if (same(n.days, WEEKDAYS)) when.push('평일')
    else if (same(n.days, WEEKEND)) when.push('주말')
    else when.push(ALERT_DAYS.filter((d) => n.days.includes(d.value)).map((d) => d.label).join('·'))
  }
  if (n.times.length > 0) when.push(ALERT_TIMES.filter((t) => n.times.includes(t.value)).map((t) => t.label).join('·'))
  const parts = when.length > 0 ? [when.join(' ')] : []
  if (n.regions.length > 0) {
    const names = n.regions.map(regionShort)
    parts.push(names.length <= 2 ? names.join('·') : `${names[0]} 외 ${names.length - 1}곳`)
  }
  return parts.length === 0 ? '모든 3교시' : parts.join(' · ')
}
