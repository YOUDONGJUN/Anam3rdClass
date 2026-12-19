import { useEffect, useMemo, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { useSearchParams } from 'react-router'
import {
  ArrowDown,
  ArrowUp,
  Ban,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Pencil,
  RotateCcw,
  ShieldAlert,
  UserCheck,
  UserMinus,
  UserX,
  X,
} from 'lucide-react'
import {
  useAdminMemberAction,
  useAdminMemberActivity,
  useAdminMembers,
  useAdminSchools,
  useAssignEmail,
  useChangeRole,
  useMemberSanctions,
  useRevokeSanction,
  useUpdateMemberProfile,
  useWithdrawMember,
} from '../../api/queries'
import type { AdminMember, School } from '../../api/types'
import { AffiliationFields } from '../../components/AffiliationFields'
import { RoleTag } from '../../components/PersonName'
import { nextSanction } from '../../lib/sanction'
import { WarnSheet } from '../../components/WarnSheet'
import { SchoolBadge } from '../../components/SchoolBadge'
import { Button, EmptyState, ErrorState, Field, FormError, Spinner } from '../../components/ui'
import { cardClass, inputClass } from '../../components/styles'
import { useToast } from '../../components/toastContext'
import { useConfirm } from '../../components/confirmContext'
import {
  countByCohort,
  countByDepartment,
  countBySchool,
  EMPTY_FILTERS,
  filterMembers,
  isLegacy,
  sortMembers,
  type Bucket,
  type MemberFilters,
  type SortDir,
  type SortKey,
} from '../../lib/members'
import { affiliation, ROLE_LABEL } from '../../lib/person'
import { formatDateTime, formatRelative } from '../../lib/time'
import { readDraft, writeDraft } from '../../lib/leaveGuard'
import { PAGE_SIZE, useIsOwner } from './common'

const MEMBER_FILTERS_KEY = 'anam3.adminMemberFilters'

// ---------------- 원우: 통계 ----------------

/**
 * 가로 막대 목록 (한 계열이라 범례 없이 제목이 무엇을 세는지 말한다).
 * 막대는 기준선에서 자라고 끝만 둥글다. 값은 막대 끝에 글자 색으로.
 */
function BarList({ title, buckets, total }: { title: string; buckets: Bucket[]; total: number }) {
  const max = Math.max(1, ...buckets.map((b) => b.count))
  return (
    <section className="min-w-0">
      <h3 className="mb-3 text-sm font-bold text-ink-2">{title}</h3>
      {buckets.length === 0 ? (
        <p className="text-sm text-ink-3">해당하는 원우가 없어요</p>
      ) : (
        <ul className="flex flex-col gap-1">
          {buckets.map((b) => {
            const share = total > 0 ? Math.round((b.count / total) * 100) : 0
            return (
              <li
                key={b.key}
                title={`${b.label} · ${b.count}명 (${share}%)`}
                className="group grid grid-cols-[minmax(0,7.5rem)_minmax(0,1fr)] items-center gap-3 rounded-md py-1 hover:bg-surface-2"
              >
                <span className="truncate text-sm text-ink-2">{b.label}</span>
                <span className="flex min-w-0 items-center gap-2">
                  <span className="relative h-2.5 flex-1" aria-hidden>
                    <span
                      className="absolute inset-y-0 left-0 rounded-r-[4px] bg-chart-bar"
                      style={{ width: `${(b.count / max) * 100}%`, minWidth: 2 }}
                    />
                  </span>
                  <span className="tabular w-14 shrink-0 text-right text-sm font-semibold text-ink">
                    {b.count}
                    <span className="ml-1 text-xs font-medium text-ink-3">{share}%</span>
                  </span>
                </span>
              </li>
            )
          })}
        </ul>
      )}
    </section>
  )
}

function MemberStats({ list: all, multiSchool }: { list: AdminMember[]; multiSchool: boolean }) {
  // 탈퇴한 원우는 세지 않는다 (현황 탭과 같은 기준)
  const list = all.filter((m) => m.status !== 'WITHDRAWN')
  const active = list.filter((m) => m.status === 'ACTIVE').length
  const unlinked = list.filter(isLegacy).length
  const tiles = [
    { label: '원우', value: list.length },
    { label: '활동 중', value: active },
    { label: '이용 정지', value: list.filter((m) => m.status === 'BANNED').length },
    { label: '예전 회원', value: unlinked },
  ]
  return (
    <section className={`${cardClass} flex flex-col px-5 py-4`} aria-label="원우 통계">
      <div className="grid grid-cols-2 gap-y-3 sm:grid-cols-4">
        {tiles.map((t) => (
          <div key={t.label}>
            <p className="text-sm text-ink-3">{t.label}</p>
            <p className="tabular mt-0.5 text-xl font-extrabold text-ink">{t.value.toLocaleString('ko-KR')}</p>
          </div>
        ))}
      </div>
      <details className="group mt-3 border-t border-line pt-3">
        <summary className="flex cursor-pointer list-none items-center gap-1 text-sm font-semibold text-ink-2">
          학교·학과·기수별 보기
          <ChevronDown className="size-4 transition-transform group-open:rotate-180" aria-hidden />
        </summary>
        <div className="mt-4 grid gap-6 sm:grid-cols-2">
          {multiSchool && <BarList title="학교별 원우" buckets={countBySchool(list)} total={list.length} />}
          <BarList title="학과별 원우" buckets={countByDepartment(list)} total={list.length} />
          <BarList title="기수별 원우" buckets={countByCohort(list)} total={list.length} />
        </div>
      </details>
    </section>
  )
}

// ---------------- 원우: 거르기 ----------------

function FilterSelect({
  label,
  value,
  onChange,
  children,
}: {
  label: string
  value: string
  onChange: (value: string) => void
  children: ReactNode
}) {
  return (
    <label className="flex min-w-0 flex-col gap-1">
      <span className="text-xs font-semibold text-ink-3">{label}</span>
      <select className={`${inputClass} h-11`} value={value} onChange={(e) => onChange(e.target.value)}>
        {children}
      </select>
    </label>
  )
}

function MemberFilterBar({
  list,
  schools,
  filters,
  onChange,
}: {
  list: AdminMember[]
  /** 등록된 모든 학교 (원우가 없는 학교도 보인다) */
  schools: School[]
  filters: MemberFilters
  onChange: (next: MemberFilters) => void
}) {
  const isOwner = useIsOwner()
  const set = (patch: Partial<MemberFilters>) => onChange({ ...filters, ...patch })
  const current = list.filter((m) => m.status !== 'WITHDRAWN')
  const countOf = (schoolId: number) => current.filter((m) => m.school.id === schoolId).length
  // 학교를 고르면 학과·기수는 그 학교 것만
  const picked = filters.school === 'all' ? null : schools.find((s) => s.id === filters.school) ?? null
  const scoped = picked ? list.filter((m) => m.school.id === picked.id) : list
  const cohorts = countByCohort(scoped.filter((m) => m.status !== 'WITHDRAWN'))
  const departmentSchools = picked ? [picked] : isOwner ? schools : schools.filter((s) => list.some((m) => m.school.id === s.id))

  return (
    <div className="flex flex-col gap-3">
      <input
        type="search"
        aria-label="원우 검색"
        placeholder="이름, 이메일, 기수, 학과, 학교로 찾기"
        className={inputClass}
        value={filters.q}
        onChange={(e) => set({ q: e.target.value })}
      />
      <div className={`grid grid-cols-2 gap-2 ${isOwner ? 'sm:grid-cols-5' : 'sm:grid-cols-4'}`}>
        {isOwner && (
          <FilterSelect
            label="학교"
            value={String(filters.school)}
            // 학교를 바꾸면 학과·기수는 처음부터
            onChange={(v) => set({ school: v === 'all' ? v : Number(v), department: 'all', cohort: 'all' })}
          >
            <option value="all">전체 ({current.length})</option>
            {schools.map((s) => (
              <option key={s.id} value={s.id}>
                {s.shortName} ({countOf(s.id)})
              </option>
            ))}
          </FilterSelect>
        )}
        <FilterSelect
          label="학과"
          value={String(filters.department)}
          onChange={(v) => set({ department: v === 'all' || v === 'none' ? v : Number(v) })}
        >
          <option value="all">전체</option>
          {departmentSchools.length === 1
            ? departmentSchools[0].departments.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.name}
                </option>
              ))
            : departmentSchools.map((s) => (
                <optgroup key={s.id} label={s.shortName}>
                  {s.departments.map((d) => (
                    <option key={d.id} value={d.id}>
                      {d.name}
                    </option>
                  ))}
                </optgroup>
              ))}
          <option value="none">학과 미입력</option>
        </FilterSelect>
        <FilterSelect label="기수" value={String(filters.cohort)} onChange={(v) => set({ cohort: v })}>
          <option value="all">전체</option>
          {cohorts.map((c) => (
            <option key={c.key} value={c.key}>
              {c.label}
            </option>
          ))}
        </FilterSelect>
        <FilterSelect label="직책" value={filters.role} onChange={(v) => set({ role: v as MemberFilters['role'] })}>
          <option value="all">전체</option>
          <option value="OWNER">{ROLE_LABEL.OWNER}</option>
          <option value="MANAGER">{ROLE_LABEL.MANAGER}</option>
          <option value="USER">{ROLE_LABEL.USER}</option>
        </FilterSelect>
        <FilterSelect label="상태" value={filters.status} onChange={(v) => set({ status: v as MemberFilters['status'] })}>
          <option value="all">전체 (탈퇴 빼고)</option>
          <option value="ACTIVE">활동 중</option>
          <option value="BANNED">이용 정지</option>
          <option value="WITHDRAWN">탈퇴</option>
        </FilterSelect>
      </div>
    </div>
  )
}

// ---------------- 원우: 그리드 ----------------

/** 원우 관리 창: 경고 단계와 기록 (잘못 준 경고는 취소) */
function SanctionSection({ m, onWarn, canWarn }: { m: AdminMember; onWarn: () => void; canWarn: boolean }) {
  const history = useMemberSanctions(m.id)
  const revoke = useRevokeSanction()
  const toast = useToast()
  const confirm = useConfirm()
  const next = nextSanction(m.strikes)
  return (
    <section className="flex flex-col gap-3 border-t border-line pt-5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="min-w-0">
          <h3 className="text-[15px] font-extrabold">경고</h3>
          <p className="text-sm break-keep text-ink-3">
            {m.strikes === 0 ? '받은 경고가 없어요' : `지금 ${m.strikes}번`}
            {canWarn && ` · 다음은 ${next.label}`}
          </p>
        </div>
        {canWarn && (
          <Button size="sm" variant="secondary" onClick={onWarn} className="shrink-0">
            <ShieldAlert className="size-4 text-danger-ink" aria-hidden />
            경고 주기
          </Button>
        )}
      </div>
      {history.data && history.data.length > 0 && (
        <ul className="flex flex-col divide-y divide-line rounded-xl border border-line">
          {history.data.map((h) => (
            <li key={h.id} className={`flex items-start gap-3 px-3.5 py-3 text-sm ${h.revokedAt ? 'opacity-60' : ''}`}>
              <div className="min-w-0 flex-1">
                <p className="font-bold text-ink">
                  {h.revokedAt ? '취소한 경고' : `${h.strike}번째 · ${h.kindLabel}`}
                  <span className="font-medium text-ink-3"> · {h.reasonLabel}</span>
                </p>
                {h.note && <p className="mt-0.5 [overflow-wrap:anywhere] whitespace-pre-wrap text-ink-2">{h.note}</p>}
                <p className="mt-0.5 text-[13px] text-ink-3">
                  {[
                    formatDateTime(h.createdAt),
                    h.actorName,
                    h.endsAt && !h.revokedAt ? `${formatDateTime(h.endsAt)}까지` : null,
                    !h.revokedAt && h.kind !== 'BAN' ? (h.acknowledgedAt ? '본인 확인함' : '본인 확인 전') : null,
                  ]
                    .filter(Boolean)
                    .map((part, i) => (
                      <span key={i}>
                        {i > 0 && ' · '}
                        <span className="whitespace-nowrap">{part}</span>
                      </span>
                    ))}
                </p>
              </div>
              {!h.revokedAt && (
                <button
                  type="button"
                  className="hit shrink-0 rounded-lg px-2 py-1 text-[13px] font-semibold text-ink-2 hover:bg-surface-2"
                  disabled={revoke.isPending}
                  onClick={async () => {
                    if (!(await confirm('이 경고를 취소할까요?\n\n• 단계에서 빠져요\n• 이 경고로 걸린 정지는 풀려요'))) return
                    revoke.mutate(h.id, {
                      onSuccess: () => toast.show('경고를 취소했어요', 'ok'),
                      onError: (e) => toast.show(e.message, 'error'),
                    })
                  }}
                >
                  취소
                </button>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

function StatusBadges({ m }: { m: AdminMember }) {
  return (
    <>
      {m.role !== 'USER' && <RoleTag role={m.role} />}
      {m.status === 'BANNED' && (
        <span className="shrink-0 rounded bg-danger-soft px-1.5 py-0.5 text-[11px] leading-none font-bold text-danger-ink">
          이용 정지
        </span>
      )}
      {m.status === 'ACTIVE' && m.suspendedUntil && (
        <span className="shrink-0 rounded bg-danger-soft px-1.5 py-0.5 text-[11px] leading-none font-bold text-danger-ink">
          {formatDateTime(m.suspendedUntil)}까지 정지
        </span>
      )}
      {m.status === 'ACTIVE' && m.strikes > 0 && (
        <span className="shrink-0 rounded bg-surface-2 px-1.5 py-0.5 text-[11px] leading-none font-bold text-danger-ink">
          경고 {m.strikes}
        </span>
      )}
      {m.status === 'WITHDRAWN' && (
        <span className="shrink-0 rounded bg-surface-2 px-1.5 py-0.5 text-[11px] leading-none font-bold text-ink-3">
          탈퇴
        </span>
      )}
      {isLegacy(m) && (
        <span className="shrink-0 rounded bg-surface-2 px-1.5 py-0.5 text-[11px] leading-none font-bold text-ink-3">
          예전 회원
        </span>
      )}
      {!m.kakaoLinked && m.hasPassword && m.status !== 'WITHDRAWN' && (
        <span className="shrink-0 rounded bg-surface-2 px-1.5 py-0.5 text-[11px] leading-none font-bold text-ink-3">
          이메일 가입
        </span>
      )}
    </>
  )
}

function SortHeader({
  label,
  sortKey,
  sort,
  onSort,
  className = '',
}: {
  label: string
  sortKey: SortKey
  sort: { key: SortKey; dir: SortDir }
  onSort: (key: SortKey) => void
  className?: string
}) {
  const active = sort.key === sortKey
  const Icon = sort.dir === 'asc' ? ArrowUp : ArrowDown
  return (
    <th
      scope="col"
      aria-sort={active ? (sort.dir === 'asc' ? 'ascending' : 'descending') : 'none'}
      className={`px-3 py-2.5 text-left text-xs font-semibold text-ink-3 ${className}`}
    >
      <button
        type="button"
        onClick={() => onSort(sortKey)}
        className={`inline-flex items-center gap-1 rounded hover:text-ink ${active ? 'text-ink' : ''}`}
      >
        {label}
        {active && <Icon className="size-3.5" aria-hidden />}
      </button>
    </th>
  )
}

function MembersGrid({ list, onOpen }: { list: AdminMember[]; onOpen: (m: AdminMember) => void }) {
  const [sort, setSort] = useState<{ key: SortKey; dir: SortDir }>({ key: 'createdAt', dir: 'desc' })
  const [page, setPage] = useState(0)
  const sorted = useMemo(() => sortMembers(list, sort.key, sort.dir), [list, sort])
  const pages = Math.max(1, Math.ceil(sorted.length / PAGE_SIZE))
  const current = Math.min(page, pages - 1) // 거르기로 목록이 줄면 마지막 쪽으로
  const rows = sorted.slice(current * PAGE_SIZE, (current + 1) * PAGE_SIZE)

  function onSort(key: SortKey) {
    setPage(0)
    setSort((s) => (s.key === key ? { key, dir: s.dir === 'asc' ? 'desc' : 'asc' } : { key, dir: key === 'name' ? 'asc' : 'desc' }))
  }

  if (list.length === 0) {
    return (
      <div className={cardClass}>
        <EmptyState title="찾는 원우가 없어요" />
      </div>
    )
  }

  return (
    <div className="flex flex-col gap-3">
      {/* 데스크톱: 표 */}
      <div className={`${cardClass} hidden overflow-x-auto md:block`}>
        <table className="w-full min-w-[720px] text-sm">
          <thead className="border-b border-line">
            <tr>
              <SortHeader label="이름" sortKey="name" sort={sort} onSort={onSort} />
              <SortHeader label="학교" sortKey="school" sort={sort} onSort={onSort} />
              <SortHeader label="학과" sortKey="department" sort={sort} onSort={onSort} />
              <SortHeader label="기수" sortKey="cohort" sort={sort} onSort={onSort} />
              <th scope="col" className="px-3 py-2.5 text-left text-xs font-semibold text-ink-3">
                이메일
              </th>
              <SortHeader label="가입" sortKey="createdAt" sort={sort} onSort={onSort} className="text-right" />
              <th scope="col" className="w-24 px-3 py-2.5">
                <span className="sr-only">편집</span>
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line">
            {/* 줄 어디를 눌러도 관리 창이 열린다. 키보드는 끝의 [편집] 버튼으로 */}
            {rows.map((m) => (
              <tr key={m.id} onClick={() => onOpen(m)} className="group cursor-pointer hover:bg-surface-2/70">
                <td className="max-w-56 px-3 py-2.5">
                  <span className="flex min-w-0 flex-wrap items-center gap-1.5">
                    <span className="truncate font-semibold text-ink">{m.name}</span>
                    <StatusBadges m={m} />
                  </span>
                </td>
                <td className="px-3 py-2.5 whitespace-nowrap">
                  <SchoolBadge school={m.school} />
                </td>
                <td className="max-w-44 truncate px-3 py-2.5 text-ink-2" title={m.departmentLabel ?? undefined}>
                  {m.departmentLabel ?? '–'}
                </td>
                <td className="tabular px-3 py-2.5 whitespace-nowrap text-ink-2">{m.cohortLabel}</td>
                <td className="max-w-48 truncate px-3 py-2.5 text-ink-2">{m.email ?? '–'}</td>
                <td className="px-3 py-2.5 text-right whitespace-nowrap text-ink-3">{formatRelative(m.createdAt)}</td>
                <td className="px-3 py-1.5 text-right">
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation()
                      onOpen(m)
                    }}
                    aria-label={`${m.name} 편집`}
                    className="inline-flex h-8 items-center gap-1 rounded-lg border border-line-strong bg-surface px-2.5 text-[13px] font-semibold whitespace-nowrap text-ink-2 transition-colors group-hover:border-accent group-hover:text-accent-ink hover:bg-surface-2"
                  >
                    <Pencil className="size-3.5" aria-hidden />
                    편집
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {/* 모바일: 카드 */}
      <ul className={`${cardClass} divide-y divide-line overflow-hidden md:hidden`}>
        {rows.map((m) => (
          <li key={m.id}>
            <button
              type="button"
              onClick={() => onOpen(m)}
              aria-label={`${m.name} 편집`}
              className="flex w-full items-center gap-3 px-4 py-3 text-left hover:bg-surface-2"
            >
              <span className="flex min-w-0 flex-1 flex-col gap-1">
                <span className="flex flex-wrap items-center gap-1.5">
                  <span className="font-bold text-ink">{m.name}</span>
                  <SchoolBadge school={m.school} />
                  <StatusBadges m={m} />
                </span>
                <span className="text-sm text-ink-2">{[m.departmentLabel, m.cohortLabel].filter(Boolean).join(' · ')}</span>
                {m.email && <span className="truncate text-[13px] text-ink-3">{m.email}</span>}
              </span>
              <span className="flex shrink-0 items-center gap-0.5 text-[13px] font-semibold text-ink-3" aria-hidden>
                <Pencil className="size-3.5" />
                편집
                <ChevronRight className="size-4" />
              </span>
            </button>
          </li>
        ))}
      </ul>

      {pages > 1 && (
        <nav aria-label="쪽 넘기기" className="flex items-center justify-between gap-3 px-1">
          <span className="tabular text-sm text-ink-3">
            {current * PAGE_SIZE + 1}–{Math.min(sorted.length, (current + 1) * PAGE_SIZE)} / {sorted.length}명
          </span>
          <span className="flex gap-2">
            <Button variant="secondary" size="sm" disabled={current === 0} onClick={() => setPage(current - 1)}>
              <ChevronLeft className="size-4" aria-hidden />
              이전
            </Button>
            <Button variant="secondary" size="sm" disabled={current >= pages - 1} onClick={() => setPage(current + 1)}>
              다음
              <ChevronRight className="size-4" aria-hidden />
            </Button>
          </span>
        </nav>
      )}
    </div>
  )
}

// ---------------- 원우: 관리 창 ----------------

/**
 * 최근 활동 (경고 · 정지를 정하기 전에 본다): 연 3교시 · 취소 · 참여 · 내보내짐 · 안 옴 · 성사 뒤 나감.
 * 걱정할 만한 숫자는 빨갛게
 */
function ActivitySection({ memberId }: { memberId: number }) {
  const { data, isPending, isError } = useAdminMemberActivity(memberId)
  if (isPending) return <Spinner label="활동 불러오는 중" />
  if (isError || !data) return <p className="text-sm text-ink-3">활동을 불러오지 못했어요</p>
  const marked = data.noShowMarked > data.noShows
  const items: Array<{ label: string; value: string; warn?: boolean; hint?: string }> = [
    {
      label: '연 3교시',
      value: `${data.hosted}개`,
      hint: data.canceledHosted > 0 ? `취소 ${data.canceledHosted}` : undefined,
      warn: data.canceledHosted >= 3,
    },
    { label: '참여', value: `${data.joined}번` },
    { label: '내보내짐', value: `${data.kicked}번`, warn: data.kicked > 0 },
    {
      label: '안 왔어요',
      value: `${data.noShows}번`,
      hint: marked ? `표시 받음 ${data.noShowMarked}` : undefined,
      warn: data.noShows > 0,
    },
    { label: `성사 뒤 나감 (${data.leaveDays}일)`, value: `${data.leftAfterReached}번`, warn: data.leftAfterReached >= 2 },
  ]
  return (
    <section className="flex flex-col gap-3" aria-labelledby="member-activity-title">
      <h3 id="member-activity-title" className="text-[15px] font-extrabold">
        최근 {data.days}일 활동
      </h3>
      <dl className="grid grid-cols-2 gap-2 sm:grid-cols-3">
        {/* 다섯 칸: 마지막 칸이 혼자 남으면 줄을 채운다 (빈 칸이 생기지 않게) */}
        {items.map((it) => (
          <div
            key={it.label}
            className={`rounded-xl px-3.5 py-2.5 last:odd:col-span-2 ${it.warn ? 'bg-danger-soft' : 'bg-surface-2'}`}
          >
            <dt className={`text-[12px] font-semibold ${it.warn ? 'text-danger-ink' : 'text-ink-3'}`}>{it.label}</dt>
            <dd className={`tabular mt-0.5 text-[17px] font-extrabold ${it.warn ? 'text-danger-ink' : 'text-ink'}`}>
              {it.value}
              {it.hint && <span className="ml-1.5 text-[12px] font-semibold text-ink-3">{it.hint}</span>}
            </dd>
          </div>
        ))}
      </dl>
      <p className="text-[13px] leading-relaxed text-ink-3">
        안 왔어요: 함께한 원우 둘 이상이 후기에서 고른 3교시
        {marked && ' · 표시 받음: 한 명이라도 고른 3교시'}
      </p>
    </section>
  )
}

export function MemberDialog({ member: m, onClose }: { member: AdminMember; onClose: () => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  const isOwner = useIsOwner()
  const toast = useToast()
  const confirm = useConfirm()
  const action = useAdminMemberAction()
  const changeRole = useChangeRole()
  const updateProfile = useUpdateMemberProfile()
  const assignEmail = useAssignEmail()
  const withdrawMember = useWithdrawMember()

  const [name, setName] = useState(m.name)
  const [cohort, setCohort] = useState(String(m.cohort))
  const [departmentId, setDepartmentId] = useState<number | null>(m.departmentId)
  const [email, setEmail] = useState('')
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const dialog = ref.current
    if (dialog && !dialog.open) dialog.showModal()
  }, [])

  // 교수는 자기 학교 원우만 관리한다. 교수·대학원장 계정은 대학원장만. 탈퇴한 원우는 관리할 것이 없다
  const withdrawn = m.status === 'WITHDRAWN'
  const canManage = !withdrawn && (isOwner || m.role === 'USER')
  const banned = m.status === 'BANNED'
  const suspended = !banned && m.suspendedUntil !== null
  // 영구 정지 · 기간 정지 모두 "정지 풀기"로 푼다
  const restricted = banned || suspended
  const [warning, setWarning] = useState(false)

  const fail = (e: Error) => setError(e.message)

  function saveProfile(e: FormEvent) {
    e.preventDefault()
    if (!departmentId) return setError('학과를 선택해 주세요')
    setError(null)
    updateProfile.mutate(
      { id: m.id, name: name.trim(), cohort: Number(cohort), departmentId },
      { onSuccess: () => toast.show('프로필을 수정했어요', 'ok'), onError: fail },
    )
  }

  function saveEmail(e: FormEvent) {
    e.preventDefault()
    setError(null)
    assignEmail.mutate(
      { id: m.id, email: email.trim() },
      {
        onSuccess: () => {
          setEmail('')
          toast.show('이메일을 넣었어요. 본인이 인증하면 이어져요', 'ok')
        },
        onError: fail,
      },
    )
  }

  return (
    <dialog
      ref={ref}
      onClose={onClose}
      aria-labelledby="member-dialog-title"
      className="m-auto max-h-[88dvh] w-[min(32rem,calc(100%-2rem))] overflow-y-auto rounded-3xl border border-line bg-surface p-0 text-ink backdrop:bg-black/45"
    >
      <div className="sticky top-0 z-10 flex items-start justify-between gap-3 border-b border-line bg-surface px-5 py-4">
        <div className="min-w-0">
          <h2 id="member-dialog-title" className="flex flex-wrap items-center gap-1.5 text-lg font-extrabold">
            {m.name}
            <SchoolBadge school={m.school} />
            <StatusBadges m={m} />
          </h2>
          <p className="mt-0.5 text-sm text-ink-2">{affiliation(m.cohortLabel, m.departmentLabel)}</p>
          <p className="truncate text-sm text-ink-3">
            {m.email ?? '학교 이메일 없음'} · 가입 {formatRelative(m.createdAt)}
          </p>
        </div>
        <button
          type="button"
          aria-label="닫기"
          onClick={() => ref.current?.close()}
          className="flex size-10 shrink-0 items-center justify-center rounded-lg text-ink-2 hover:bg-surface-2"
        >
          <X className="size-5" aria-hidden />
        </button>
      </div>

      <div className="flex flex-col gap-6 px-5 py-5">
        {!withdrawn && <ActivitySection memberId={m.id} />}
        {withdrawn && (
          <p className="rounded-xl bg-surface-2 px-4 py-3 text-sm text-ink-2">
            탈퇴한 원우예요. 개인정보는 지워졌어요.
          </p>
        )}
        {!withdrawn && !canManage && (
          <p className="rounded-xl bg-surface-2 px-4 py-3 text-sm text-ink-2">
            {ROLE_LABEL[m.role]} 계정은 대학원장만 관리할 수 있어요.
          </p>
        )}

        {canManage && (
          <form onSubmit={saveProfile} className="flex flex-col gap-4" noValidate>
            <h3 className="text-[15px] font-extrabold">이름·기수·학과 수정</h3>
            <p className="-mt-2 text-sm text-ink-3">원우가 요청하면 여기서 수정해요</p>
            <Field label="이름">
              {({ id }) => <input id={id} className={inputClass} value={name} onChange={(e) => setName(e.target.value)} />}
            </Field>
            <AffiliationFields
              schoolId={m.school.id}
              cohort={cohort}
              departmentId={departmentId}
              onCohortChange={setCohort}
              onDepartmentChange={setDepartmentId}
            />
            <Button type="submit" loading={updateProfile.isPending} disabled={!name.trim() || !cohort || !departmentId} className="self-start">
              저장
            </Button>
          </form>
        )}

        {isOwner && isLegacy(m) && (
          <form onSubmit={saveEmail} className="flex flex-col gap-3 border-t border-line pt-5" noValidate>
            <h3 className="text-[15px] font-extrabold">학교 이메일 넣어 두기</h3>
            <p className="-mt-1 text-sm leading-relaxed text-ink-3">
              카카오로 아직 안 들어온 예전 회원이에요.
              <br />
              이메일을 넣어 두면 본인 인증 때 이 계정으로 이어져요.
            </p>
            <div className="flex gap-2">
              <input
                type="email"
                inputMode="email"
                aria-label="학교 이메일"
                className={`${inputClass} min-w-0 flex-1`}
                placeholder={m.email ?? 'hong@korea.ac.kr'}
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
              <Button type="submit" variant="secondary" loading={assignEmail.isPending} disabled={!email.trim()} className="shrink-0">
                넣기
              </Button>
            </div>
          </form>
        )}

        {canManage && m.role !== 'OWNER' && <SanctionSection m={m} onWarn={() => setWarning(true)} canWarn={!banned} />}
        {warning && <WarnSheet memberId={m.id} name={m.name} strikes={m.strikes} onClose={() => setWarning(false)} />}

        {canManage && m.role !== 'OWNER' && (
          <div className="flex flex-wrap gap-2 border-t border-line pt-5">
            {isOwner && !banned && (
              <Button
                variant="secondary"
                size="sm"
                loading={changeRole.isPending}
                onClick={async () => {
                  const next = m.role === 'MANAGER' ? 'USER' : 'MANAGER'
                  const message =
                    next === 'MANAGER'
                      ? `${m.name} 님을 ${m.school.shortName} 교수로 임명할까요?\n\n${m.school.shortName} 원우·3교시·공지·신고를 관리하게 돼요.`
                      : `${m.name} 님의 교수 직책을 내려놓을까요?`
                  if (!(await confirm(message))) return
                  changeRole.mutate(
                    { id: m.id, role: next },
                    {
                      onSuccess: () => toast.show(next === 'MANAGER' ? '교수로 임명했어요' : '원우로 돌아갔어요', 'ok'),
                      onError: fail,
                    },
                  )
                }}
              >
                {m.role === 'MANAGER' ? <UserMinus className="size-4" aria-hidden /> : <UserCheck className="size-4" aria-hidden />}
                {m.role === 'MANAGER' ? '교수 해임' : '교수 임명'}
              </Button>
            )}
            {canManage && (
              <Button
                size="sm"
                variant={restricted ? 'secondary' : 'danger'}
                loading={action.isPending}
                onClick={async () => {
                  if (restricted && !(await confirm(`${m.name} 님의 정지를 지금 풀까요?\n\n• 경고 기록은 남아요. 단계에서 빼려면 그 경고를 취소해 주세요`))) return
                  if (!restricted && !(await confirm(`${m.name} 님의 이용을 영구 정지할까요?

• 바로 로그아웃되고 다시 로그인할 수 없어요
• 그 사람이 연, 아직 모이기 전인 3교시는 함께하는 원우에게 넘어가요 (아무도 없으면 취소)
• 모이기 전인 3교시에서는 빠져요${
  m.role === 'MANAGER' ? '\n• 교수 직책도 풀려요. 정지를 풀어도 직책은 돌아오지 않아요' : ''
}`))) return
                  action.mutate(
                    { id: m.id, action: restricted ? 'unban' : 'ban' },
                    { onSuccess: () => toast.show(restricted ? '정지를 풀었어요' : '이용을 정지했어요', 'ok'), onError: fail },
                  )
                }}
              >
                {restricted ? <RotateCcw className="size-4" aria-hidden /> : <Ban className="size-4" aria-hidden />}
                {restricted ? '정지 풀기' : '영구 정지'}
              </Button>
            )}
          </div>
        )}

        {isOwner && !withdrawn && m.role !== 'OWNER' && (
          <div className="flex flex-col gap-2 rounded-xl border border-danger/40 px-4 py-4">
            <p className="text-[15px] font-extrabold text-danger-ink">탈퇴시키기</p>
            <p className="text-sm text-ink-2">이름·이메일·카카오 연결을 지워요. 되돌릴 수 없어요.</p>
            <Button
              size="sm"
              variant="danger"
              className="self-start"
              loading={withdrawMember.isPending}
              onClick={async () => {
                if (
                  !(await confirm(
                    `${m.name} 님을 탈퇴시킬까요?\n\n• 이름·이메일·로그인 연결이 지워져요\n• 연 3교시는 함께하는 원우에게 넘어가요 (아무도 없으면 취소)\n• 모집 중인 3교시에서는 빠져요\n• 같은 학교 이메일로 다시 가입할 수는 있어요`,
                  ))
                )
                  return
                withdrawMember.mutate(m.id, {
                  onSuccess: () => {
                    toast.show('탈퇴시켰어요', 'ok')
                    ref.current?.close()
                  },
                  onError: fail,
                })
              }}
            >
              <UserX className="size-4" aria-hidden />
              탈퇴시키기
            </Button>
          </div>
        )}

        <FormError message={error} />
      </div>
    </dialog>
  )
}

export function Members() {
  const { data, isPending, error, refetch } = useAdminMembers()
  const schools = useAdminSchools()
  const isOwner = useIsOwner()
  // 거르기는 이 탭(세션)에 기억한다 — 3교시를 보고 뒤로 와도 그대로. 홈의 할 일에서 왔으면(?only=) 그것만
  const [params, setParams] = useSearchParams()
  const onlyParam = params.get('only')
  const [filters, setFiltersState] = useState<MemberFilters>(() =>
    onlyParam === 'duplicates' || onlyParam === 'legacy'
      ? { ...EMPTY_FILTERS, only: onlyParam }
      : (readDraft<MemberFilters>(MEMBER_FILTERS_KEY) ?? EMPTY_FILTERS),
  )
  const setFilters = (next: MemberFilters) => {
    setFiltersState(next)
    writeDraft(MEMBER_FILTERS_KEY, next)
  }
  const [openId, setOpenId] = useState<number | null>(null)

  const filtered = useMemo(() => (data ? filterMembers(data, filters) : []), [data, filters])

  if (isPending || schools.isPending) return <Spinner />
  // 처음 불러오기가 실패했을 때만 (열어 둔 원우 수정 창은 다시 불러오기가 실패해도 그대로)
  if (!data) return <ErrorState message={error?.message ?? '불러오지 못했어요'} onRetry={() => refetch()} />
  if (!schools.data)
    return <ErrorState message={schools.error?.message ?? '불러오지 못했어요'} onRetry={() => schools.refetch()} />

  const multiSchool = isOwner
  const opened = openId === null ? undefined : data.find((m) => m.id === openId)

  return (
    <div className="flex flex-col gap-5">
      <MemberFilterBar list={data} schools={schools.data} filters={filters} onChange={setFilters} />
      {filters.only && (
        <p className="-mt-2 flex items-center gap-2 text-sm font-semibold text-ink-2">
          {filters.only === 'duplicates' ? '중복 가입 의심만 보는 중' : '아직 안 들어온 예전 회원만 보는 중'}
          <button
            type="button"
            className="hit text-accent-ink underline underline-offset-2"
            onClick={() => {
              setFilters({ ...filters, only: undefined })
              setParams(
                (p) => {
                  p.delete('only')
                  return p
                },
                { replace: true },
              )
            }}
          >
            모두 보기
          </button>
        </p>
      )}
      <MemberStats list={filtered} multiSchool={multiSchool} />
      {!isOwner && (
        <p className="px-1 text-sm text-ink-3">우리 학교 원우 · 이메일은 가려져요</p>
      )}
      {/* 거르기가 바뀌면 첫 쪽부터 (5쪽을 보다 검색하면 결과 뒤쪽만 보이지 않게) */}
      <MembersGrid key={JSON.stringify(filters)} list={filtered} onOpen={(m) => setOpenId(m.id)} />
      {/* 목록이 새로 고쳐져도 같은 원우를 계속 보여준다 */}
      {opened && <MemberDialog key={opened.id} member={opened} onClose={() => setOpenId(null)} />}
    </div>
  )
}

/** 다른 탭(신고)에서 원우 한 명을 바로 연다. 관리할 수 없는 원우(교수에게 다른 학교 등)면 알려 주고 닫는다 */
export function MemberDialogById({ id, onClose }: { id: number; onClose: () => void }) {
  const { data, isPending } = useAdminMembers()
  const toast = useToast()
  const found = data?.find((m) => m.id === id)
  const missing = !isPending && !found
  useEffect(() => {
    if (!missing) return
    toast.show('원우 목록에 없는 사람이에요', 'error')
    onClose()
  }, [missing, toast, onClose])
  if (!found) return null
  return <MemberDialog key={found.id} member={found} onClose={onClose} />
}
