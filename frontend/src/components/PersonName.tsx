import { Crown, EyeOff } from 'lucide-react'
import type { PersonView, RankingCategory, Role } from '../api/types'
import { affiliation, ROLE_LABEL } from '../lib/person'
import { crownLabel } from '../lib/ranking'
import { SchoolBadge } from './SchoolBadge'

/** 직책 표시 (대학원장·교수). 이름 옆에 붙는다: "유동준 [대학원장] · 61기 · 인융" */
export function RoleTag({ role = 'OWNER', className = '' }: { role?: Exclude<Role, 'USER'>; className?: string }) {
  const tone = role === 'OWNER' ? 'bg-exit text-on-exit' : 'bg-board text-on-board'
  return (
    <span className={`shrink-0 rounded px-1.5 py-0.5 text-[11px] leading-none font-bold ${tone} ${className}`}>
      {ROLE_LABEL[role]}
    </span>
  )
}

/** 이번 달 방장왕·출석왕 1등 배지 (이름 옆) */
export function CrownTag({ category }: { category: RankingCategory }) {
  const label = crownLabel(category)
  return (
    <span
      className="inline-flex shrink-0 items-center gap-0.5 rounded bg-accent-soft px-1.5 py-0.5 text-[11px] leading-none font-bold text-accent-ink"
      title={`이번 달 ${label} 1등`}
    >
      <Crown className="size-3" strokeWidth={2.6} aria-hidden />
      {label}
      <span className="sr-only"> (이번 달 1등)</span>
    </span>
  )
}

/**
 * "김*대 · 61기 · 인융" — 가려진 이름이면 작은 아이콘으로 알려준다.
 * 이번 달 방장왕·출석왕 1등이면 배지가 붙는다.
 * showSchool 이면 학교 배지를 붙인다 (연합 3교시처럼 여러 학교 사람이 섞일 때).
 * wrap 이면 좁은 화면에서 이름을 자르지 않고 기수·배지를 다음 줄로 넘긴다 (참여자 노선도).
 */
export function PersonName({
  person,
  showMe = true,
  showSchool = false,
  wrap = false,
  maskedHint,
}: {
  person: PersonView
  showMe?: boolean
  showSchool?: boolean
  wrap?: boolean
  /** 가려진 이름이면 아이콘 옆에 붙일 말 ("성사되면 공개"). 없으면 아이콘만 */
  maskedHint?: string
}) {
  return (
    <span className={`inline-flex min-w-0 items-center ${wrap ? 'flex-wrap gap-x-1.5 gap-y-1' : 'gap-1.5'}`}>
      <span className="truncate font-semibold">{person.name}</span>
      {person.owner && <RoleTag />}
      {person.masked && !maskedHint && <EyeOff className="size-3.5 shrink-0 opacity-60" aria-label="이름 가려짐" />}
      {person.crowns?.map((c) => <CrownTag key={c} category={c} />)}
      <span className="shrink-0 whitespace-nowrap opacity-70">
        {wrap ? '' : '· '}
        {affiliation(person.cohortLabel, person.departmentLabel)}
      </span>
      {person.masked && maskedHint && (
        <span className="inline-flex shrink-0 items-center gap-1 rounded-md bg-surface-2 px-1.5 py-0.5 text-[12px] font-semibold whitespace-nowrap text-ink-3">
          <EyeOff className="size-3" aria-hidden />
          {maskedHint}
        </span>
      )}
      {showSchool && <SchoolBadge school={person.school} />}
      {showMe && person.me && (
        <span className="shrink-0 rounded bg-board px-1.5 py-0.5 text-[11px] font-bold text-on-board">나</span>
      )}
    </span>
  )
}
