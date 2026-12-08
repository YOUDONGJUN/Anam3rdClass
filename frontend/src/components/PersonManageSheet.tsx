import { Crown, Flag, UserMinus } from 'lucide-react'
import { useHostTool } from '../api/queries'
import type { MeetupDetail, PersonView } from '../api/types'
import { affiliation } from '../lib/person'
import { BottomSheet } from './BottomSheet'
import { useConfirm } from './confirmContext'
import { buttonClass } from './styles'
import { useToast } from './toastContext'

function label(p: PersonView) {
  return `${p.name} · ${affiliation(p.cohortLabel, p.departmentLabel)}`
}

/**
 * 원우 관리 (참여자 옆 ⋯ — 연 사람 · 교수 · 대학원장): 연 사람 넘기기 · 내보내기, 그리고 신고·차단.
 * 신고 창 안에 숨어 있던 연 사람 도구를 따로 뺐다 (못 가게 된 연 사람이 넘기는 길을 못 찾고 취소하지 않게)
 */
export function PersonManageSheet({
  m,
  person,
  onReport,
  onClose,
}: {
  m: MeetupDetail
  person: PersonView
  onReport: () => void
  onClose: () => void
}) {
  const hostTool = useHostTool()
  const toast = useToast()
  const confirm = useConfirm()
  const staff = !m.hosting

  async function run(kind: 'kick' | 'transfer') {
    const ok =
      kind === 'kick'
        ? await confirm({
            title: `${person.name} 님을 내보낼까요?`,
            body: ['이 3교시에 다시 참여할 수 없어요', staff ? '운영진이 내보냈다고 알림이 가요' : '내보냈다고 알림이 가요'],
            confirmLabel: '내보내기',
            danger: true,
          })
        : await confirm({
            title: `${person.name} 님에게 연 사람을 넘길까요?`,
            body: staff
              ? ['넘겨받은 원우가 수정·취소·확정을 맡아요', '원래 연 사람에게도 알림이 가요']
              : ['넘겨받은 원우가 수정·취소·확정을 맡아요', '나는 참여자로 남아요'],
            confirmLabel: '넘기기',
          })
    if (!ok || person.ref === null) return
    hostTool.mutate(
      { id: m.id, ref: person.ref, kind },
      {
        onSuccess: () => {
          toast.show(kind === 'kick' ? '내보냈어요' : '연 사람을 넘겼어요', 'ok')
          onClose()
        },
        onError: (e) => toast.show(e.message, 'error'),
      },
    )
  }

  return (
    <BottomSheet title="원우 관리" onClose={onClose}>
      <p className="text-[15px] font-bold text-ink">{label(person)}</p>
      <div className="mt-4 flex flex-col gap-2.5">
        {!person.host && (
          <button
            type="button"
            disabled={hostTool.isPending}
            onClick={() => void run('transfer')}
            className={buttonClass('secondary', 'lg', 'w-full justify-start')}
          >
            <Crown className="size-5" aria-hidden />
            연 사람 넘기기
          </button>
        )}
        {!person.host && (
          <button
            type="button"
            disabled={hostTool.isPending}
            onClick={() => void run('kick')}
            className={buttonClass('secondary', 'lg', 'w-full justify-start')}
          >
            <UserMinus className="size-5" aria-hidden />
            내보내기
          </button>
        )}
        <button type="button" onClick={onReport} className={buttonClass('ghost', 'lg', 'w-full justify-start text-danger-ink')}>
          <Flag className="size-5" aria-hidden />
          신고·차단
        </button>
      </div>
    </BottomSheet>
  )
}

/**
 * 연 사람이 못 가게 됐을 때: 함께하는 원우 중 한 명에게 연 사람을 넘기고 나는 빠진다 (3교시를 통째로 취소하지 않아도 되게).
 * 마감 뒤에도 되고 나간 횟수에 세지 않는다 (서버 transferHost leave)
 */
export function HandOverSheet({ m, onClose }: { m: MeetupDetail; onClose: () => void }) {
  const hostTool = useHostTool()
  const toast = useToast()
  const confirm = useConfirm()
  const others = m.participants.filter((p) => !p.me && !p.host && p.ref !== null && !p.withdrawn)

  async function pick(p: PersonView) {
    const ok = await confirm({
      title: `${p.name} 님에게 넘기고 빠질까요?`,
      body: ['넘겨받은 원우가 수정·취소·확정을 맡아요', '나는 이 3교시에서 빠져요 · 나간 횟수에는 세지 않아요'],
      confirmLabel: '넘기고 빠지기',
    })
    if (!ok || p.ref === null) return
    hostTool.mutate(
      { id: m.id, ref: p.ref, kind: 'transfer', leave: true },
      {
        onSuccess: () => {
          toast.show('연 사람을 넘기고 빠졌어요', 'ok')
          onClose()
        },
        onError: (e) => toast.show(e.message, 'error'),
      },
    )
  }

  return (
    <BottomSheet title="누구에게 넘길까요?" onClose={onClose}>
      <p className="text-[15px] leading-relaxed text-ink-2">
        못 가게 됐어도 3교시를 취소하지 않아도 돼요. 함께하는 원우에게 연 사람을 넘기고 빠지면, 남은 원우끼리 그대로 모여요.
      </p>
      {others.length === 0 ? (
        <p className="mt-4 rounded-xl bg-surface-2 px-4 py-3 text-[15px] text-ink-2">
          아직 넘길 원우가 없어요. 못 가게 되면 3교시를 취소해 주세요.
        </p>
      ) : (
        <ul className="mt-4 flex flex-col gap-2">
          {others.map((p) => (
            <li key={p.ref}>
              <button
                type="button"
                disabled={hostTool.isPending}
                onClick={() => void pick(p)}
                className={buttonClass('secondary', 'lg', 'w-full justify-start')}
              >
                <Crown className="size-5 shrink-0" aria-hidden />
                <span className="min-w-0 truncate">{label(p)}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </BottomSheet>
  )
}
