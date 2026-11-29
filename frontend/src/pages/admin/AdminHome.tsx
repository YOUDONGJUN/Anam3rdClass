import { ChevronRight, CircleCheck, Copy, Flag, History, TriangleAlert } from 'lucide-react'
import {
  useAdminErrors,
  useAdminMeetups,
  useAdminMembers,
  useAdminReports,
  useAdminSchools,
  useAdminStats,
} from '../../api/queries'
import { MeetupRow } from '../../components/MeetupRow'
import { REASON_LABEL } from '../../lib/report'
import { SchoolBadge } from '../../components/SchoolBadge'
import { EmptyState, ErrorState, Spinner } from '../../components/ui'
import { cardClass } from '../../components/styles'
import { useNow } from '../../lib/hooks'
import { findDuplicates, isLegacy, type MemberFilters } from '../../lib/members'
import { type Tab, useIsOwner, PLACEHOLDER_COHORT } from './common'

// ---------------- 홈: 할 일 + 한눈에 ----------------

interface Task {
  key: string
  tone: 'danger' | 'warn' | 'info'
  Icon: typeof Flag
  title: string
  detail?: string
  action: string
  tab: Tab
  /** 원우 탭을 열 때 함께 거를 것 */
  only?: MemberFilters['only']
}

function TaskList({ tasks, onGo }: { tasks: Task[]; onGo: (tab: Tab, only?: MemberFilters['only']) => void }) {
  if (tasks.length === 0) {
    return (
      <div className={`${cardClass} flex items-center gap-3 px-5 py-4`}>
        <CircleCheck className="size-5 shrink-0 text-ok" aria-hidden />
        <p className="font-semibold text-ink">지금 처리할 일이 없어요</p>
      </div>
    )
  }
  const tone = {
    danger: 'bg-danger-soft text-danger-ink',
    warn: 'bg-exit/30 text-ink',
    info: 'bg-surface-2 text-ink-2',
  }
  return (
    <ul className={`${cardClass} divide-y divide-line overflow-hidden`}>
      {tasks.map((t) => (
        <li key={t.key}>
          <button
            type="button"
            onClick={() => onGo(t.tab, t.only)}
            className="flex w-full items-center gap-3 px-5 py-4 text-left transition-colors hover:bg-surface-2"
          >
            <span className={`flex size-9 shrink-0 items-center justify-center rounded-full ${tone[t.tone]}`}>
              <t.Icon className="size-4" aria-hidden />
            </span>
            <span className="min-w-0 flex-1">
              <span className="block font-bold text-balance text-ink">{t.title}</span>
              {t.detail && <span className="mt-0.5 block truncate text-sm text-ink-3">{t.detail}</span>}
            </span>
            <span className="flex shrink-0 items-center gap-0.5 text-sm font-semibold text-accent-ink">
              {t.action}
              <ChevronRight className="size-4" aria-hidden />
            </span>
          </button>
        </li>
      ))}
    </ul>
  )
}

export function AdminHome({ onGo }: { onGo: (tab: Tab, only?: MemberFilters['only']) => void }) {
  const isOwner = useIsOwner()
  const stats = useAdminStats()
  const members = useAdminMembers()
  const meetups = useAdminMeetups()
  const reports = useAdminReports()
  const schools = useAdminSchools()
  const errors = useAdminErrors(isOwner)
  const now = useNow()

  if (stats.isPending || members.isPending || meetups.isPending || reports.isPending || schools.isPending) return <Spinner />
  const failed = [stats, members, meetups, reports, schools].find((q) => q.isError && !q.data)
  if (failed?.error) return <ErrorState message={failed.error.message} onRetry={() => failed.refetch()} />
  if (!stats.data || !members.data || !meetups.data || !reports.data || !schools.data) return null

  const s = stats.data
  const current = members.data.filter((m) => m.status !== 'WITHDRAWN')
  const openReports = reports.data.filter((r) => r.status === 'OPEN')
  const placeholder = schools.data.filter((x) => x.latestCohort === PLACEHOLDER_COHORT)
  const noDepartments = schools.data.filter((x) => !x.departments.some((d) => d.active))
  const legacy = current.filter((m) => isLegacy(m) && m.status === 'ACTIVE')
  const duplicates = findDuplicates(members.data)

  const tasks: Task[] = []
  if (openReports.length > 0)
    tasks.push({
      key: 'reports',
      tone: 'danger',
      Icon: Flag,
      title: `처리 안 된 신고 ${openReports.length}건`,
      detail: REASON_LABEL[openReports[0].reason] + (openReports.length > 1 ? ` 외 ${openReports.length - 1}건` : ''),
      action: '확인',
      tab: 'reports',
    })
  if (isOwner && placeholder.length > 0)
    tasks.push({
      key: 'cohort',
      tone: 'warn',
      Icon: TriangleAlert,
      title: `최신 기수 확인 필요 ${placeholder.length}곳`,
      detail: placeholder.map((x) => x.shortName).join(' · '),
      action: '설정',
      tab: 'schools',
    })
  if (isOwner && noDepartments.length > 0)
    tasks.push({
      key: 'departments',
      tone: 'warn',
      Icon: TriangleAlert,
      title: `학과가 없는 학교 ${noDepartments.length}곳`,
      detail: noDepartments.map((x) => x.shortName).join(' · '),
      action: '설정',
      tab: 'schools',
    })
  if (duplicates.length > 0)
    tasks.push({
      key: 'duplicates',
      tone: 'warn',
      Icon: Copy,
      title: `중복 가입 의심 ${duplicates.length}건`,
      detail:
        duplicates
          .slice(0, 2)
          .map((g) => `${g[0].school.shortName} ${g[0].name} ${g[0].cohortLabel} · ${g.length}개 계정`)
          .join(', ') + (duplicates.length > 2 ? ` 외 ${duplicates.length - 2}건` : ''),
      action: '보기',
      tab: 'members',
      only: 'duplicates',
    })
  const openErrors = errors.data?.open ?? 0
  if (isOwner && openErrors > 0)
    tasks.push({
      key: 'errors',
      tone: 'warn',
      Icon: TriangleAlert,
      title: `해결 안 된 오류 ${openErrors}개`,
      detail: errors.data?.items.find((e) => !e.resolved)?.message,
      action: '보기',
      tab: 'errors',
    })
  if (isOwner && legacy.length > 0)
    tasks.push({
      key: 'legacy',
      tone: 'info',
      Icon: History,
      title: `아직 안 들어온 예전 회원 ${legacy.length}명`,
      detail: '예전 계정 · 처음 들어올 때 이어져요',
      action: '보기',
      tab: 'members',
      only: 'legacy',
    })

  const kpis = [
    { label: '원우', value: s.members },
    { label: '3교시', value: s.meetups },
    { label: '성사', value: s.confirmedMeetups },
    { label: '공지', value: s.notices },
  ]

  const upcoming = meetups.data
    .filter((m) => (m.status === 'RECRUITING' || m.status === 'CONFIRMED') && new Date(m.meetAt) > now)
    .sort((a, b) => a.meetAt.localeCompare(b.meetAt))
    .slice(0, 3)

  return (
    <div className="flex flex-col gap-8">
      <section className="flex flex-col gap-3">
        <h2 className="px-1 text-[17px] font-extrabold text-ink">할 일</h2>
        <TaskList tasks={tasks} onGo={onGo} />
      </section>

      <section className={`${cardClass} grid grid-cols-2 sm:grid-cols-4 sm:divide-x sm:divide-line`} aria-label="한눈에">
        {kpis.map((k) => (
          <div key={k.label} className="px-5 py-4">
            <p className="text-sm text-ink-3">{k.label}</p>
            <p className="tabular mt-0.5 text-2xl font-extrabold text-ink">{k.value.toLocaleString('ko-KR')}</p>
          </div>
        ))}
      </section>

      {isOwner ? (
        <section className="flex flex-col gap-3">
          <h2 className="px-1 text-[17px] font-extrabold text-ink">학교별</h2>
          <ul className={`${cardClass} divide-y divide-line overflow-hidden`}>
            {schools.data.map((school) => {
              const count = current.filter((m) => m.school.id === school.id).length
              const meetupCount = meetups.data.filter((m) => m.school.id === school.id).length
              const reportCount = openReports.filter((r) => r.school?.id === school.id).length
              const temp = school.latestCohort === PLACEHOLDER_COHORT
              return (
                <li key={school.id} className="flex flex-wrap items-center gap-x-4 gap-y-1.5 px-5 py-3.5">
                  <span className="flex min-w-0 flex-1 basis-40 items-center gap-2">
                    <SchoolBadge school={school} />
                    <span className="truncate text-sm text-ink-3">{school.graduateSchool}</span>
                  </span>
                  <span className="tabular flex shrink-0 items-center gap-3 text-sm text-ink-2">
                    <span>원우 <b className="text-ink">{count}</b></span>
                    <span>3교시 <b className="text-ink">{meetupCount}</b></span>
                    <span className={reportCount > 0 ? 'font-semibold text-danger-ink' : ''}>
                      신고 <b>{reportCount}</b>
                    </span>
                    <span className={temp ? 'rounded bg-exit/30 px-1.5 py-0.5 font-semibold text-ink' : ''}>
                      {temp ? '기수 미정' : `최신 ${school.latestCohort}기`}
                    </span>
                  </span>
                </li>
              )
            })}
          </ul>
        </section>
      ) : (
        <section className="flex flex-col gap-3">
          <h2 className="px-1 text-[17px] font-extrabold text-ink">다가오는 우리 학교 3교시</h2>
          {upcoming.length === 0 ? (
            <div className={cardClass}>
              <EmptyState title="다가오는 3교시가 없어요" />
            </div>
          ) : (
            <div className={`${cardClass} divide-y divide-line overflow-hidden`}>
              {upcoming.map((m) => (
                <MeetupRow key={m.id} meetup={m} now={now} showDate />
              ))}
            </div>
          )}
        </section>
      )}
    </div>
  )
}
