import { Check, Home, MapPin } from 'lucide-react'
import type { ChatPoll, GeoPoint } from '../../api/types'
import { distanceMeters, formatDistance } from '../../lib/geo'
import { MAP_PROVIDERS } from '../../lib/map'

/**
 * "2차 갈 사람?" 카드. 가고 싶은 곳을 누르면 바로 고른다 (여러 곳 · 다시 누르면 빼기).
 * "집 갈래요"를 누르면 고른 곳이 풀린다. 카드를 연 원우 · 연 사람이 [정하기] → 정한 곳은 지도로 바로 연다
 */
export function AfterCard({
  poll,
  mine,
  canVote,
  canDecide,
  origin,
  onVote,
  onPass,
  onDecide,
}: {
  poll: ChatPoll
  mine: boolean
  canVote: boolean
  /** 정하기: 카드를 연 원우 · 연 사람 */
  canDecide: boolean
  /** 1차 장소 (거리 표시) */
  origin: GeoPoint | null
  onVote: (optionIds: number[]) => void
  onPass: (pass: boolean) => void
  onDecide: () => void
}) {
  const after = poll.after
  const decided = after?.decidedOptionId ?? null
  const open = !poll.closed && canVote
  const chosen = poll.options.filter((o) => o.mine).map((o) => o.id)
  const place = poll.options.find((o) => o.id === decided) ?? null
  const kakao = MAP_PROVIDERS[0]

  function pick(id: number) {
    if (!open) return
    onVote(chosen.includes(id) ? chosen.filter((x) => x !== id) : [...chosen, id])
  }

  return (
    <div
      className={`w-[18rem] max-w-full rounded-2xl border px-3.5 py-3 ${
        mine ? 'border-accent/40 bg-accent/10' : 'border-line bg-surface'
      }`}
    >
      <p className="text-[12px] font-bold text-ink-3">{decided !== null ? '2차 정했어요' : poll.closed ? '마감된 2차' : '2차 · 여러 곳 골라도 돼요'}</p>
      <p className="mt-0.5 text-[16px] leading-snug font-extrabold text-ink">
        {place ? (
          <>
            🍻 2차는 <span className="[overflow-wrap:anywhere]">{place.label}</span>
          </>
        ) : (
          `🍻 ${poll.question}`
        )}
      </p>

      {place && (
        <a
          href={kakao.url(place.label, place.location)}
          target="_blank"
          rel="noreferrer"
          className="mt-2.5 flex min-h-11 items-center justify-center gap-1.5 rounded-xl bg-accent px-3 text-[14px] font-bold text-on-accent"
        >
          <MapPin className="size-4" aria-hidden />
          {kakao.label}에서 보기
        </a>
      )}

      <ul className="mt-2.5 flex flex-col gap-1.5" role="group" aria-label="2차 장소">
        {poll.options.map((o) => {
          const far = origin && o.location ? formatDistance(distanceMeters(origin, o.location)) : null
          const winner = o.id === decided
          return (
            <li key={o.id} className={`relative ${decided !== null && !winner ? 'opacity-55' : ''}`}>
              <button
                type="button"
                role="checkbox"
                aria-checked={o.mine}
                disabled={!open}
                onClick={() => pick(o.id)}
                className={`flex min-h-11 w-full items-center gap-2.5 rounded-xl border py-2 pl-3 text-left text-[14px] transition-colors ${
                  decided === null ? 'pr-11' : 'pr-3'
                } ${o.mine || winner ? 'border-accent bg-surface font-bold text-ink' : 'border-line-strong bg-surface text-ink-2'} ${
                  open ? 'hover:border-accent' : ''
                }`}
              >
                {/* 고르는 동안은 네모 칸, 정한 뒤에는 정한 곳에만 ✓ */}
                {(!poll.closed || winner) && (
                  <span
                    className={`flex size-5 shrink-0 items-center justify-center rounded-md border ${
                      o.mine || winner ? 'border-accent bg-accent text-on-accent' : 'border-line-strong bg-surface'
                    }`}
                    aria-hidden
                  >
                    {(o.mine || winner) && <Check className="size-3.5" strokeWidth={3} />}
                  </span>
                )}
                <span className="min-w-0 flex-1">
                  <span className="block leading-snug [overflow-wrap:anywhere]">{o.label}</span>
                  <span className="tabular mt-0.5 block text-[12px] font-normal text-ink-3">
                    {o.count}명{far && ` · 1차에서 ${far}`}
                  </span>
                </span>
              </button>
              {decided === null && (
                <a
                  href={kakao.url(o.label, o.location)}
                  target="_blank"
                  rel="noreferrer"
                  aria-label={`${o.label} 지도에서 보기`}
                  className="absolute top-1/2 right-1 flex size-9 -translate-y-1/2 items-center justify-center rounded-lg text-ink-3 hover:bg-surface-2 hover:text-ink"
                >
                  <MapPin className="size-4" aria-hidden />
                </a>
              )}
            </li>
          )
        })}
      </ul>

      {open && (
        <button
          type="button"
          aria-pressed={after?.passed ?? false}
          onClick={() => onPass(!(after?.passed ?? false))}
          className={`mt-1.5 flex min-h-11 w-full items-center justify-center gap-1.5 rounded-xl border text-[14px] font-semibold transition-colors ${
            after?.passed ? 'border-ink-2 bg-surface-2 text-ink' : 'border-line-strong bg-surface text-ink-2 hover:border-ink-3'
          }`}
        >
          <Home className="size-4" aria-hidden />
          {after?.passed ? '집 갈래요 · 취소' : '오늘은 집 갈래요'}
        </button>
      )}

      <div className="mt-2 flex flex-wrap items-center justify-between gap-x-2 gap-y-1 text-[12px] text-ink-3">
        <span>
          갈래요 {poll.voters}명 · 집 {after?.passes ?? 0}명
        </span>
        {canDecide && open && decided === null && (
          <button type="button" onClick={onDecide} className="hit font-bold text-accent-ink underline underline-offset-2">
            2차 정하기
          </button>
        )}
      </div>
    </div>
  )
}
