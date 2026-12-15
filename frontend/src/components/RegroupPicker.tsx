import { Check } from 'lucide-react'
import type { PersonView } from '../api/types'

/** 다시 모이기: 지난 3교시에서 함께한 원우 중 다시 부를 원우 고르기 (처음엔 모두 골라 둔다) */
export function RegroupPicker({
  people,
  picked,
  onChange,
}: {
  people: PersonView[]
  picked: number[]
  onChange: (refs: number[]) => void
}) {
  const all = people.length > 0 && picked.length === people.length
  const toggle = (ref: number) => onChange(picked.includes(ref) ? picked.filter((r) => r !== ref) : [...picked, ref])
  return (
    <fieldset className="flex flex-col gap-3">
      <legend className="mb-1 text-[15px] font-semibold text-ink">지난번 원우 다시 부르기</legend>
      <div className="-mt-1 flex items-start justify-between gap-3">
        <p className="text-[13px] text-ink-3">
          고른 원우에게 &lsquo;다시 모여요&rsquo; 알림이 가요. 함께했던 원우 알림을 꺼 둔 원우는 받지 않아요.
        </p>
        <button
          type="button"
          className="hit shrink-0 text-sm font-semibold text-accent-ink"
          onClick={() => onChange(all ? [] : people.map((p) => p.ref!))}
        >
          {all ? '모두 빼기' : '모두 고르기'}
        </button>
      </div>
      <div className="flex flex-wrap gap-2">
        {people.map((p) => {
          const on = picked.includes(p.ref!)
          return (
            <label
              key={p.ref}
              className={`flex min-h-11 cursor-pointer items-center gap-2 rounded-full border px-3.5 text-[15px] font-semibold transition-colors has-focus-visible:ring-2 has-focus-visible:ring-accent ${
                on ? 'border-board bg-board text-on-board' : 'border-line-strong bg-surface text-ink-2 hover:border-ink-3'
              }`}
            >
              <input type="checkbox" checked={on} onChange={() => toggle(p.ref!)} className="sr-only" />
              {on && <Check className="size-4 shrink-0" strokeWidth={3} aria-hidden />}
              {p.name}
              <span className={`text-[13px] font-medium ${on ? 'text-on-board-2' : 'text-ink-3'}`}>{p.cohortLabel}</span>
            </label>
          )
        })}
      </div>
    </fieldset>
  )
}
