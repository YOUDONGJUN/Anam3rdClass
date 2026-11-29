import { useCallback, useState } from 'react'
import { useSearchParams } from 'react-router'
import { useAdminErrors, useAdminStats } from '../api/queries'
import { useAuth } from '../auth/AuthContext'
import { RoleTag } from '../components/PersonName'
import { Segmented } from '../components/ui'
import { FeedbackStatsPanel } from './AdminFeedbackStats'
import type { MemberFilters } from '../lib/members'
import type { Tab } from './admin/common'
import { AdminHome } from './admin/AdminHome'
import { MemberDialogById, Members } from './admin/AdminMembers'
import { Meetups } from './admin/AdminMeetups'
import { Reports } from './admin/AdminReports'
import { Actions } from './admin/AdminActions'
import { Schools } from './admin/AdminSchools'
import { Errors } from './admin/AdminErrors'
import { MetricsPanel } from './admin/AdminMetrics'

const TABS: readonly Tab[] = ['home', 'members', 'reports', 'meetups', 'schools', 'stats', 'actions', 'errors']

export function AdminPage() {
  const { member } = useAuth()
  // 탭은 주소에 둔다 — 신고에서 3교시를 보고 뒤로 와도 그 탭으로
  const [params, setParams] = useSearchParams()
  const tabParam = params.get('tab') as Tab | null
  const tab: Tab = tabParam && TABS.includes(tabParam) ? tabParam : 'home'
  const setTab = (next: Tab, only?: MemberFilters['only']) =>
    setParams(next === 'home' ? {} : { tab: next, ...(only ? { only } : {}) }, { replace: true })
  /** 신고 탭에서 후기에서 온 신고만 보기 (대학원장) */
  const [feedbackOnly, setFeedbackOnly] = useState(false)
  /** 신고 카드에서 이름을 눌러 연 원우 */
  const [openMemberId, setOpenMemberId] = useState<number | null>(null)
  const closeMember = useCallback(() => setOpenMemberId(null), [])
  const stats = useAdminStats()
  const open = stats.data?.openReports ?? 0
  const owner = member?.role === 'OWNER'
  const errors = useAdminErrors(owner)
  const openErrors = errors.data?.open ?? 0
  const go = (next: Tab, only?: MemberFilters['only']) => {
    setFeedbackOnly(false)
    setTab(next, only)
  }
  return (
    <div>
      <div className="mb-6 flex flex-col gap-4 lg:flex-row lg:items-end lg:justify-between">
        <div>
          <h1 className="flex items-center gap-2 text-[28px] leading-tight font-extrabold tracking-[-0.03em] text-ink">
            관리
            {member && member.role !== 'USER' && <RoleTag role={member.role} />}
          </h1>
          <p className="mt-1 text-[15px] text-ink-2">
            {member?.role === 'OWNER' ? '모든 학교' : `${member?.school.shortName}`}
          </p>
        </div>
        <Segmented
          label="관리 메뉴"
          value={tab}
          onChange={go}
          options={[
            { value: 'home', label: '홈' },
            { value: 'reports', label: open > 0 ? `신고 ${open}` : '신고' },
            { value: 'members', label: '원우' },
            { value: 'meetups', label: '3교시' },
            { value: 'schools', label: '학교' },
            // 후기 통계 · 조치 기록 · 운영(백업 · 오류)은 대학원장만
            ...(owner
              ? [
                  { value: 'stats' as const, label: '통계' },
                  { value: 'actions' as const, label: '기록' },
                  { value: 'errors' as const, label: openErrors > 0 ? `운영 ${openErrors}` : '운영' },
                ]
              : []),
          ]}
        />
      </div>
      {tab === 'home' && <AdminHome onGo={go} />}
      {tab === 'members' && <Members />}
      {tab === 'reports' && (
        <Reports feedbackOnly={feedbackOnly} onFeedbackOnly={setFeedbackOnly} onOpenMember={setOpenMemberId} />
      )}
      {tab === 'meetups' && <Meetups />}
      {tab === 'schools' && <Schools />}
      {tab === 'stats' && owner && <MetricsPanel />}
      {tab === 'stats' && owner && <div className="h-8" aria-hidden />}
      {tab === 'stats' && owner && (
        <FeedbackStatsPanel
          onOpenReports={() => {
            setTab('reports')
            setFeedbackOnly(true)
          }}
        />
      )}
      {tab === 'actions' && owner && <Actions onOpenMember={setOpenMemberId} />}
      {tab === 'errors' && owner && <Errors />}
      {openMemberId !== null && <MemberDialogById id={openMemberId} onClose={closeMember} />}
    </div>
  )
}
