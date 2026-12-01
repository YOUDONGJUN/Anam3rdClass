import { useEffect, useRef, type CSSProperties } from 'react'
import { Link } from 'react-router'
import { Crown, EyeOff, MessagesSquare } from 'lucide-react'
import type { MeetupDetail, PersonView } from '../api/types'
import { celebrateHaptic } from '../lib/native'
import { affiliation, maskName } from '../lib/person'
import { markRevealSeen, REVEAL_CARDS, revealOrder, wasVisible } from '../lib/reveal'
import { buttonClass } from './styles'

/** 첫 카드가 뒤집히기까지 · 카드 사이 간격 · 한 장 뒤집는 시간 (ms) */
const START = 450
const STEP = 170
const FLIP = 620

/** 축하 조각 (원 둘레로 퍼진다) */
const BURST = Array.from({ length: 14 }, (_, i) => {
  const angle = (i / 14) * Math.PI * 2
  const far = 90 + (i % 3) * 28
  return { x: Math.round(Math.cos(angle) * far), y: Math.round(Math.sin(angle) * far * 0.7), hue: i % 3 }
})

function NameFace({ p, showSchool }: { p: PersonView; showSchool: boolean }) {
  const sub = [showSchool ? p.school.shortName : null, affiliation(p.cohortLabel, p.departmentLabel)].filter(Boolean).join(' · ')
  return (
    <>
      <span className="flex max-w-full items-center gap-1 text-[17px] leading-tight font-extrabold text-ink">
        {p.host && <Crown className="size-4 shrink-0 text-accent-ink" aria-label="연 사람" />}
        <span className="min-w-0 truncate">{p.me ? `${p.name} (나)` : p.name}</span>
      </span>
      {sub && <span className="mt-0.5 max-w-full truncate text-[12px] text-ink-3">{sub}</span>}
    </>
  )
}

/**
 * 성사 순간 이름 공개: 가려졌던 이름 카드가 한 장씩 뒤집히며 실명이 보이고, 다 뒤집히면 폰이 짧게 울린다.
 * 열리자마자 "본 3교시"로 적어 두어 다시 열어도 또 뜨지 않는다. 움직임 줄이기를 켠 폰에서는 바로 이름이 보인다
 */
export function RevealDialog({ m, onClose }: { m: MeetupDetail; onClose: () => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  /** 창이 열리면 브라우저가 스크롤 영역(카드 목록)을 잡아 테두리가 생긴다 — 제목 줄을 잡는다 */
  const head = useRef<HTMLDivElement>(null)
  const people = revealOrder(m.participants)
  const shown = people.slice(0, REVEAL_CARDS)
  const more = people.length - shown.length
  const flippers = shown.filter((p) => !wasVisible(p))
  const done = START + Math.max(0, flippers.length - 1) * STEP + FLIP

  useEffect(() => {
    const dialog = ref.current
    if (dialog && !dialog.open) dialog.showModal()
    head.current?.focus({ preventScroll: true })
    markRevealSeen(m.id)
    const reduce = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
    const timer = window.setTimeout(() => void celebrateHaptic(), reduce ? 0 : done)
    return () => window.clearTimeout(timer)
  }, [m.id, done])

  return (
    <dialog
      ref={ref}
      onClose={onClose}
      aria-labelledby="reveal-title"
      className="m-0 h-dvh max-h-none w-full max-w-none overflow-hidden bg-board p-0 text-on-board backdrop:bg-black/60"
    >
      <div className="mx-auto flex h-full w-full max-w-lg flex-col px-4 pt-[calc(20px+env(safe-area-inset-top))] pb-[calc(16px+env(safe-area-inset-bottom))]">
        <div ref={head} tabIndex={-1} className="relative shrink-0 text-center outline-none">
          <span className="reveal-pop inline-block rounded-full bg-ok px-3.5 py-1 text-[13px] font-black tracking-[0.12em] text-white shadow-md">
            성사
          </span>
          <h2 id="reveal-title" className="mt-3 text-[24px] leading-tight font-extrabold">
            오늘 3교시 멤버예요
          </h2>
          <p className="mt-1.5 truncate text-[14px] text-on-board-2">{m.title}</p>
          {/* 다 뒤집히면 한 번 터지는 조각 */}
          <span aria-hidden className="pointer-events-none absolute top-1/2 left-1/2">
            {BURST.map((b, i) => (
              <span
                key={i}
                className={`reveal-burst absolute size-2 rounded-full ${b.hue === 0 ? 'bg-accent' : b.hue === 1 ? 'bg-ok' : 'bg-on-board'}`}
                style={{ '--x': `${b.x}px`, '--y': `${b.y}px`, '--d': `${done}ms` } as CSSProperties}
              />
            ))}
          </span>
        </div>

        <ul className="mt-6 grid min-h-0 flex-1 auto-rows-min grid-cols-2 outline-none gap-2.5 overflow-y-auto overscroll-contain px-0.5 pb-2 [perspective:900px] min-[420px]:grid-cols-3">
          {shown.map((p, i) => {
            const flip = !wasVisible(p)
            const delay = flip ? START + flippers.indexOf(p) * STEP : 0
            return (
              <li key={p.ref ?? `p-${i}`} className="h-[76px]">
                {flip ? (
                  <div
                    className="reveal-flip relative size-full [transform-style:preserve-3d]"
                    style={{ '--d': `${delay}ms` } as CSSProperties}
                  >
                    <div className="absolute inset-0 flex flex-col items-center justify-center gap-1 rounded-2xl border border-board-line bg-board-2 px-2 [backface-visibility:hidden]">
                      <EyeOff className="size-4 text-on-board-2" aria-hidden />
                      <span className="max-w-full truncate text-[17px] font-extrabold tracking-[0.06em] text-on-board-2">
                        {maskName(p.name)}
                      </span>
                    </div>
                    <div className="absolute inset-0 flex flex-col items-center justify-center rounded-2xl bg-surface px-2 shadow-lg [backface-visibility:hidden] [transform:rotateY(180deg)]">
                      <NameFace p={p} showSchool={m.audience === 'ALL'} />
                    </div>
                  </div>
                ) : (
                  <div className="flex size-full flex-col items-center justify-center rounded-2xl bg-surface px-2 opacity-90">
                    <NameFace p={p} showSchool={m.audience === 'ALL'} />
                  </div>
                )}
              </li>
            )
          })}
          {more > 0 && (
            <li className="flex h-[76px] items-center justify-center rounded-2xl border border-dashed border-board-line text-[15px] font-bold text-on-board-2">
              +{more}명
            </li>
          )}
        </ul>

        <p className="mt-3 shrink-0 text-center text-[13px] text-on-board-2">이제 서로 이름이 보여요. 톡방에서 인사해 보세요</p>
        <div className="mt-3 flex shrink-0 gap-2.5">
          <button
            type="button"
            onClick={() => ref.current?.close()}
            className="h-12 flex-1 rounded-xl border border-board-line text-[15px] font-bold text-on-board hover:bg-board-2"
          >
            닫기
          </button>
          <Link
            to={`/meetups/${m.id}/chat`}
            onClick={() => ref.current?.close()}
            className={buttonClass('ok', 'lg', 'flex-[1.4]')}
          >
            <MessagesSquare className="size-5" aria-hidden />
            톡방 가기
          </Link>
        </div>
      </div>
    </dialog>
  )
}
