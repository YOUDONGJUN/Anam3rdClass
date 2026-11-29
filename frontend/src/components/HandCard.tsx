import { Link } from 'react-router'
import { Hand, Plus } from 'lucide-react'
import { useHands, useRaiseHand } from '../api/queries'
import { buttonClass, cardClass } from './styles'
import { useToast } from './toastContext'

/**
 * "오늘 한잔?" 손들기 — 3교시를 먼저 열기 민망할 때 익명으로 손만 든다.
 * 우리 학교에서 몇 명이 손들었는지만 보이고, 다 모이면 손든 원우에게만 알린다.
 */
export function HandCard() {
  const hands = useHands()
  const raise = useRaiseHand()
  const toast = useToast()
  const h = hands.data
  if (!h) return null
  const gathered = h.raised && h.count >= h.gather
  const left = Math.max(0, h.gather - h.count)

  function toggle() {
    raise.mutate(!h?.raised, {
      onSuccess: (s) =>
        toast.show(
          s.raised
            ? s.count >= s.gather
              ? `${s.count}명 모였어요! 먼저 여는 원우가 3교시를 열어 주세요`
              : `손들었어요. ${s.gather - s.count}명 더 손들면 알려 드릴게요`
            : '손을 내렸어요',
        ),
      onError: (e) => toast.show(e.message, 'error'),
    })
  }

  return (
    <section
      aria-labelledby="hand-title"
      className={`${cardClass} mb-6 flex flex-col gap-3 px-4 py-4 ${gathered ? 'ring-2 ring-accent/60' : ''}`}
    >
      <div className="flex min-w-0 items-start gap-3">
        <span
          className={`flex size-10 shrink-0 items-center justify-center rounded-xl ${
            h.raised ? 'bg-accent text-on-accent' : 'bg-surface-2 text-ink-2'
          }`}
          aria-hidden
        >
          <Hand className="size-5" />
        </span>
        <div className="min-w-0 flex-1">
          <h2 id="hand-title" className="text-[16px] leading-snug font-extrabold text-ink">
            {gathered ? `오늘 한잔? ${h.count}명 모였어요!` : h.raised ? '손들었어요 · 오늘 한잔?' : '오늘 한잔 생각 있으세요?'}
          </h2>
          <p className="mt-0.5 text-[13px] leading-snug text-ink-3">
            {gathered
              ? '먼저 여는 원우가 3교시를 열면 손든 원우에게 바로 알려요.'
              : h.count > 0
                ? `우리 학교에서 ${h.count}명 손들었어요 · ${left}명 더 모이면 손든 원우에게만 알려요.`
                : `손만 들어 두면 ${h.gather}명이 모일 때 손든 원우에게만 알려요.`}{' '}
            누가 손들었는지는 아무도 몰라요.
          </p>
        </div>
      </div>
      <div className="flex flex-wrap gap-2">
        {gathered && (
          <Link to="/meetups/new?hand=1" className={buttonClass('primary', 'md', 'min-w-0 flex-1')}>
            <Plus className="size-5" aria-hidden />
            3교시 열기
          </Link>
        )}
        <button
          type="button"
          onClick={toggle}
          disabled={raise.isPending}
          aria-pressed={h.raised}
          className={buttonClass(h.raised ? 'secondary' : 'primary', 'md', gathered ? 'shrink-0' : 'min-w-0 flex-1')}
        >
          {h.raised ? '손 내리기' : '🙋 손들기'}
        </button>
      </div>
    </section>
  )
}
