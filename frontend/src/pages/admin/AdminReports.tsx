import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { Ban, Check, Frown, RotateCcw, ShieldAlert, TriangleAlert } from 'lucide-react'
import { ADMIN_PAGE, useAdminMemberAction, useAdminReports, useResolveReport } from '../../api/queries'
import type { Report } from '../../api/types'
import { REASON_LABEL } from '../../lib/report'
import { FLAG_REPORTERS, nextSanction } from '../../lib/sanction'
import { WarnSheet } from '../../components/WarnSheet'
import { SchoolBadge } from '../../components/SchoolBadge'
import { Button, EmptyState, ErrorState, Spinner } from '../../components/ui'
import { cardClass } from '../../components/styles'
import { useToast } from '../../components/toastContext'
import { useConfirm } from '../../components/confirmContext'
import { formatDateTime, formatRelative } from '../../lib/time'
import { useIsOwner } from './common'

// ---------------- 신고 ----------------

const TARGET_LABEL: Record<Report['targetType'], string> = { MEETUP: '3교시', NOTICE: '공지', MEMBER: '사람' }

function ReportCard({ r, onOpenMember }: { r: Report; onOpenMember: (memberId: number) => void }) {
  const resolve = useResolveReport()
  const action = useAdminMemberAction()
  const toast = useToast()
  const confirm = useConfirm()
  const isOwner = useIsOwner()
  const open = r.status === 'OPEN'
  // 대학원장은 아무도 막을 수 없고, 교수는 다른 교수를 막을 수 없다
  const canBan = r.memberRole === 'USER' || (r.memberRole === 'MANAGER' && isOwner)
  const [warning, setWarning] = useState(false)
  // 서로 다른 원우 여럿이 같은 사람을 신고 — 자동으로 막지는 않고 먼저 보라고 표시한다
  const flagged = r.reporterCount >= FLAG_REPORTERS
  return (
    <li className={`flex flex-col gap-2.5 px-5 py-4 ${open ? '' : 'opacity-70'}`}>
      {warning && r.memberId && (
        <WarnSheet
          memberId={r.memberId}
          name={r.memberName ?? ''}
          strikes={r.memberStrikes}
          reason={r.reason}
          reportId={open ? r.id : null}
          onClose={() => setWarning(false)}
        />
      )}
      <div className="flex flex-wrap items-center gap-1.5">
        {flagged && (
          <span className="inline-flex items-center gap-1 rounded bg-danger px-1.5 py-0.5 text-[11px] leading-none font-bold text-white">
            <TriangleAlert className="size-3" aria-hidden />
            주의 · 원우 {r.reporterCount}명 신고
          </span>
        )}
        <span
          className={`rounded px-1.5 py-0.5 text-[11px] leading-none font-bold ${
            open ? 'bg-danger-soft text-danger-ink' : 'bg-surface-2 text-ink-3'
          }`}
        >
          {open ? '처리 전' : '처리 완료'}
        </span>
        <span className="rounded bg-board px-1.5 py-0.5 text-[11px] leading-none font-bold text-on-board">
          {TARGET_LABEL[r.targetType]}
        </span>
        <span className="text-[15px] font-bold text-ink">{REASON_LABEL[r.reason]}</span>
        {r.school && <SchoolBadge school={r.school} />}
        {r.fromFeedback && (
          <span className="inline-flex items-center gap-1 rounded bg-accent-soft px-1.5 py-0.5 text-[11px] leading-none font-bold text-accent-ink">
            <Frown className="size-3" aria-hidden />
            3교시 후기에서
          </span>
        )}
        <span className="ml-auto text-sm text-ink-3">{formatRelative(r.createdAt)}</span>
      </div>
      <div className="flex flex-col gap-0.5 text-sm text-ink-2">
        {r.meetupId && (
          <p>
            3교시{' '}
            <Link to={`/meetups/${r.meetupId}`} className="font-semibold text-accent-ink underline underline-offset-4">
              {r.meetupTitle}
            </Link>
          </p>
        )}
        {r.targetType === 'NOTICE' &&
          (r.noticeId ? (
            <p>
              공지{' '}
              <Link to={`/notices/${r.noticeId}`} className="font-semibold text-accent-ink underline underline-offset-4">
                {r.noticeTitle}
              </Link>
            </p>
          ) : (
            <p>지워진 공지</p>
          ))}
        {r.memberName && (
          <p>
            {r.targetType === 'MEMBER' ? '신고된 사람' : r.targetType === 'MEETUP' ? '연 사람' : '쓴 사람'}{' '}
            {r.memberId ? (
              // 이름을 누르면 원우 탭에서 찾지 않고 바로 원우 관리 창
              <button
                type="button"
                onClick={() => onOpenMember(r.memberId!)}
                className="font-bold text-ink underline decoration-line-strong underline-offset-4 hover:decoration-ink"
              >
                {r.memberName}
              </button>
            ) : (
              <b className="text-ink">{r.memberName}</b>
            )}
            {r.memberAffiliation && ` · ${r.memberAffiliation}`}
            {r.memberBanned && ' · 이용 정지'}
            {!r.memberBanned && r.memberSuspendedUntil && (
              <span className="font-semibold text-danger-ink">
                {' · '}
                <span className="whitespace-nowrap">{formatDateTime(r.memberSuspendedUntil)}까지 정지</span>
              </span>
            )}
            {!r.memberBanned && r.memberStrikes > 0 && (
              <span className="text-danger-ink">
                {' · '}
                <span className="whitespace-nowrap">경고 {r.memberStrikes}번</span>
              </span>
            )}
          </p>
        )}
        {r.targetSnapshot && (
          <details className="mt-1 rounded-lg border border-line px-3 py-2">
            <summary className="cursor-pointer text-[13px] font-semibold text-ink-3">신고 당시 내용</summary>
            <p className="mt-1.5 whitespace-pre-wrap text-ink">{r.targetSnapshot}</p>
          </details>
        )}
        {r.detail && <p className="mt-1 rounded-lg bg-surface-2 px-3 py-2 whitespace-pre-wrap text-ink">{r.detail}</p>}
      </div>
      <div className="flex flex-wrap gap-2">
        {open && r.memberId && !r.memberBanned && canBan && (
          <Button size="sm" variant="secondary" onClick={() => setWarning(true)}>
            <ShieldAlert className="size-4 text-danger-ink" aria-hidden />
            {nextSanction(r.memberStrikes).kind === 'WARNING' ? '경고' : `경고 (${nextSanction(r.memberStrikes).label})`}
          </Button>
        )}
        {open && r.memberId && !r.memberBanned && canBan && (
          <Button
            size="sm"
            variant="danger"
            loading={action.isPending}
            onClick={async () => {
              if (!(await confirm(`${r.memberName} 님을 영구 정지할까요? (경고 없이 바로)

• 바로 로그아웃되고 다시 로그인할 수 없어요
• 그 사람이 연, 아직 모이기 전인 3교시는 함께하는 원우에게 넘어가요 (아무도 없으면 취소)
• 모이기 전인 3교시에서는 빠져요${
  r.memberRole === 'MANAGER' ? '\n• 교수 직책도 풀려요. 정지를 풀어도 직책은 돌아오지 않아요' : ''
}`))) return
              action.mutate(
                { id: r.memberId!, action: 'ban' },
                { onSuccess: () => toast.show('이용을 정지했어요', 'ok'), onError: (e) => toast.show(e.message, 'error') },
              )
            }}
          >
            <Ban className="size-4" aria-hidden />
            영구 정지
          </Button>
        )}
        <Button
          size="sm"
          variant="secondary"
          loading={resolve.isPending}
          onClick={() =>
            resolve.mutate(
              { id: r.id, resolved: open },
              {
                onSuccess: () => toast.show(open ? '처리 완료로 바꿨어요' : '다시 처리 전으로 바꿨어요', 'ok'),
                onError: (e) => toast.show(e.message, 'error'),
              },
            )
          }
        >
          {open ? <Check className="size-4" aria-hidden /> : <RotateCcw className="size-4" aria-hidden />}
          {open ? '처리 완료' : '다시 열기'}
        </Button>
      </div>
    </li>
  )
}

/** 신고 목록 위 보기 칩 (전체 · 후기에서) */
function FilterChip({ active, onClick, children }: { active: boolean; onClick: () => void; children: ReactNode }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={`h-8 rounded-full px-3 text-[13px] font-bold transition-colors ${
        active
          ? 'bg-board text-on-board shadow-[0_2px_0_rgb(0_0_0/0.25)]'
          : 'border border-line-strong bg-surface text-ink shadow-[0_2px_0_var(--line-strong)] hover:bg-surface-2'
      }`}
    >
      {children}
    </button>
  )
}

/**
 * 신고 목록. 대학원장은 "후기에서" 온 신고만 모아 볼 수 있다 (통계의 "신고 탭에서 보기"로 오면 그렇게 열린다).
 * 교수에게는 후기에서 온 신고라는 표시가 내려오지 않는다.
 */
export function Reports({
  feedbackOnly,
  onFeedbackOnly,
  onOpenMember,
}: {
  feedbackOnly: boolean
  onFeedbackOnly: (on: boolean) => void
  onOpenMember: (memberId: number) => void
}) {
  // 최근 200개씩 (오래된 신고는 '더 보기')
  const [limit, setLimit] = useState(ADMIN_PAGE)
  const { data, isPending, isFetching, error, refetch } = useAdminReports(limit)
  const isOwner = useIsOwner()
  if (isPending) return <Spinner />
  if (!data) return <ErrorState message={error?.message ?? '불러오지 못했어요'} onRetry={() => refetch()} />
  const fromFeedback = data.filter((r) => r.fromFeedback)
  const canFilter = isOwner && fromFeedback.length > 0
  const list = canFilter && feedbackOnly ? fromFeedback : data
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center justify-between gap-2 px-1">
        <p className="text-sm text-ink-3">
          {isOwner ? '모든 학교 신고' : '우리 학교 신고'} · 신고한 사람은 안 보여요
        </p>
        {canFilter && (
          <div role="group" aria-label="신고 보기" className="flex gap-1.5">
            <FilterChip active={!feedbackOnly} onClick={() => onFeedbackOnly(false)}>
              전체 {data.length}
            </FilterChip>
            <FilterChip active={feedbackOnly} onClick={() => onFeedbackOnly(true)}>
              후기에서 {fromFeedback.length}
            </FilterChip>
          </div>
        )}
      </div>
      {list.length === 0 ? (
        <div className={cardClass}>
          <EmptyState title="들어온 신고가 없어요" />
        </div>
      ) : (
        <ul className={`${cardClass} divide-y divide-line overflow-hidden`}>
          {list.map((r) => (
            <ReportCard key={r.id} r={r} onOpenMember={onOpenMember} />
          ))}
        </ul>
      )}
      {data.length >= limit && (
        <Button variant="secondary" loading={isFetching} onClick={() => setLimit((n) => n + ADMIN_PAGE)} className="self-center">
          지난 신고 더 보기
        </Button>
      )}
    </div>
  )
}
