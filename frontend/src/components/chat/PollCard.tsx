import { Check, Lock, Vote } from 'lucide-react'
import type { ChatPoll } from '../../api/types'

/**
 * 톡방 투표 카드. 누르면 바로 고른다 (한 개 고르기: 바꾸기 · 다시 누르면 취소 / 여러 개: 켜고 끄기).
 * 누가 무엇을 골랐는지는 보이지 않고 수만 보인다
 */
export function PollCard({
  poll,
  mine,
  canVote,
  canClose,
  onVote,
  onClose,
}: {
  poll: ChatPoll
  mine: boolean
  canVote: boolean
  canClose: boolean
  onVote: (optionIds: number[]) => void
  onClose: () => void
}) {
  const chosen = poll.options.filter((o) => o.mine).map((o) => o.id)
  const top = Math.max(0, ...poll.options.map((o) => o.count))
  const open = !poll.closed && canVote

  function pick(id: number) {
    if (!open) return
    const has = chosen.includes(id)
    if (poll.multiple) onVote(has ? chosen.filter((x) => x !== id) : [...chosen, id])
    else onVote(has ? [] : [id])
  }

  return (
    <div
      className={`w-[min(17rem,72vw)] max-w-full rounded-2xl border px-3.5 py-3 ${
        mine ? 'border-accent/40 bg-accent/10' : 'border-line bg-surface'
      }`}
    >
      <p className="flex items-center gap-1.5 text-[12px] font-bold text-ink-3">
        {poll.closed ? <Lock className="size-3.5" aria-hidden /> : <Vote className="size-3.5" aria-hidden />}
        {poll.closed ? '마감된 투표' : poll.multiple ? '투표 · 여러 개 고르기' : '투표'}
      </p>
      <p className="mt-1 text-[15px] leading-snug font-bold [overflow-wrap:anywhere] text-ink">{poll.question}</p>
      <ul className="mt-2.5 flex flex-col gap-1.5" role={poll.multiple ? 'group' : 'radiogroup'} aria-label={poll.question}>
        {poll.options.map((o) => {
          const share = poll.voters > 0 ? Math.round((o.count / poll.voters) * 100) : 0
          const leading = poll.closed && o.count > 0 && o.count === top
          return (
            <li key={o.id}>
              <button
                type="button"
                role={poll.multiple ? 'checkbox' : 'radio'}
                aria-checked={o.mine}
                disabled={!open}
                onClick={() => pick(o.id)}
                className={`relative flex min-h-11 w-full items-center gap-2 overflow-hidden rounded-xl border px-3 text-left text-[14px] transition-colors ${
                  o.mine ? 'border-accent bg-surface font-bold text-ink' : 'border-line-strong bg-surface text-ink-2'
                } ${open ? 'hover:border-accent' : ''}`}
              >
                <span
                  className={`absolute inset-y-0 left-0 ${leading ? 'bg-accent/25' : 'bg-accent/12'}`}
                  style={{ width: `${share}%` }}
                  aria-hidden
                />
                <span
                  className={`relative flex size-5 shrink-0 items-center justify-center border ${poll.multiple ? 'rounded-md' : 'rounded-full'} ${
                    o.mine ? 'border-accent bg-accent text-on-accent' : 'border-line-strong bg-surface'
                  }`}
                  aria-hidden
                >
                  {o.mine && <Check className="size-3.5" strokeWidth={3} />}
                </span>
                <span className="relative min-w-0 flex-1 py-2 [overflow-wrap:anywhere]">{o.label}</span>
                <span className="tabular relative shrink-0 text-[13px] font-semibold text-ink-3">{o.count}명</span>
              </button>
            </li>
          )
        })}
      </ul>
      <div className="mt-2 flex items-center justify-between gap-2 text-[12px] text-ink-3">
        <span>
          {poll.voters}명 참여{poll.voted ? ' · 나도 골랐어요' : ''}
        </span>
        {canClose && (
          <button type="button" onClick={onClose} className="hit font-semibold text-ink-2 underline underline-offset-2">
            마감하기
          </button>
        )}
      </div>
    </div>
  )
}
