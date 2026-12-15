import { useState } from 'react'
import { Check } from 'lucide-react'
import type { PersonView } from '../api/types'
import { noShowCandidates } from '../lib/feedback'
import { affiliation } from '../lib/person'
import { buttonClass } from './styles'

/**
 * 후기의 "안 온 원우" 고르기 (선택, 익명). 함께한 원우 둘 이상이 같은 원우를 고르면 그 원우는 출석에서 빠진다.
 * 고른 사람도 골린 사람도 아무에게 보이지 않는다
 */
export function NoShowPicker({
  people,
  pending,
  onSubmit,
  initial = [],
}: {
  people: PersonView[]
  pending: boolean
  onSubmit: (refs: number[]) => void
  /** 미리 골라 둘 원우 (체크인을 쓴 3교시: 체크인하지 않은 원우) */
  initial?: number[]
}) {
  const [picked, setPicked] = useState<number[]>(initial)
  const candidates = noShowCandidates(people)
  const toggle = (ref: number) =>
    setPicked((list) => (list.includes(ref) ? list.filter((r) => r !== ref) : [...list, ref]))

  return (
    <div>
      <ul className="mt-4 flex flex-wrap gap-2" aria-label="함께하기로 한 원우">
        {candidates.map((p) => {
          const on = picked.includes(p.ref!)
          return (
            <li key={p.ref}>
              <button
                type="button"
                aria-pressed={on}
                onClick={() => toggle(p.ref!)}
                className={`flex min-h-11 items-center gap-1.5 rounded-xl border px-3 py-2 text-left text-[15px] font-bold transition-colors ${
                  on ? 'border-danger bg-danger-soft text-danger-ink' : 'border-line-strong bg-surface text-ink hover:bg-surface-2'
                }`}
              >
                {on && <Check className="size-4 shrink-0" strokeWidth={3} aria-hidden />}
                <span>
                  {p.name}
                  <span className="ml-1 text-[13px] font-medium text-ink-3">
                    {affiliation(p.cohortLabel, p.departmentLabel)}
                  </span>
                </span>
              </button>
            </li>
          )
        })}
      </ul>
      <button
        type="button"
        disabled={pending}
        onClick={() => onSubmit(picked)}
        className={buttonClass(picked.length === 0 ? 'primary' : 'danger', 'lg', 'mt-4 w-full')}
      >
        {picked.length === 0 ? '모두 왔어요' : `${picked.length}명 안 왔어요 · 보내기`}
      </button>
    </div>
  )
}
