import { useState, type FormEvent } from 'react'
import { Plus, X } from 'lucide-react'
import type { PollDraft } from '../../api/chat'
import { BottomSheet } from '../BottomSheet'
import { Button } from '../ui'
import { inputClass } from '../styles'

const MAX_OPTIONS = 6

/** 톡방 투표 만들기: 2차 장소 · 시간처럼 함께 정할 것 */
export function PollSheet({ onClose, onCreate }: { onClose: () => void; onCreate: (draft: PollDraft) => Promise<void> }) {
  const [question, setQuestion] = useState('')
  const [options, setOptions] = useState<string[]>(['', ''])
  const [multiple, setMultiple] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const filled = options.map((o) => o.trim()).filter(Boolean)
  const distinct = new Set(filled)
  const ready = question.trim().length > 0 && distinct.size >= 2

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!ready || busy) return
    setBusy(true)
    setError(null)
    try {
      await onCreate({ question: question.trim(), options: [...distinct], multiple })
      onClose()
    } catch (err) {
      setError(err instanceof Error ? err.message : '투표를 만들지 못했어요')
      setBusy(false)
    }
  }

  return (
    <BottomSheet
      title="투표 만들기"
      onClose={onClose}
      footer={
        <Button type="submit" form="poll-form" size="lg" className="w-full" disabled={!ready || busy}>
          투표 올리기
        </Button>
      }
    >
      <form id="poll-form" onSubmit={submit} className="flex flex-col gap-4">
        <label className="flex flex-col gap-1.5">
          <span className="text-[14px] font-semibold text-ink">무엇을 정할까요?</span>
          <input
            value={question}
            maxLength={100}
            onChange={(e) => setQuestion(e.target.value)}
            placeholder="예: 2차 어디로 갈까요?"
            className={inputClass}
            autoFocus
          />
        </label>
        <fieldset className="flex flex-col gap-2">
          <legend className="mb-1.5 text-[14px] font-semibold text-ink">선택지</legend>
          {options.map((o, i) => (
            <div key={i} className="flex items-center gap-2">
              <input
                aria-label={`선택지 ${i + 1}`}
                value={o}
                maxLength={40}
                onChange={(e) => setOptions((list) => list.map((x, j) => (j === i ? e.target.value : x)))}
                placeholder={i === 0 ? '예: 호프' : i === 1 ? '예: 노래방' : `선택지 ${i + 1}`}
                className={`${inputClass} min-w-0 flex-1`}
              />
              {options.length > 2 && (
                <button
                  type="button"
                  aria-label={`선택지 ${i + 1} 빼기`}
                  onClick={() => setOptions((list) => list.filter((_, j) => j !== i))}
                  className="flex size-11 shrink-0 items-center justify-center rounded-xl text-ink-3 hover:bg-surface-2 hover:text-ink"
                >
                  <X className="size-4" aria-hidden />
                </button>
              )}
            </div>
          ))}
          {options.length < MAX_OPTIONS && (
            <button
              type="button"
              onClick={() => setOptions((list) => [...list, ''])}
              className="hit inline-flex items-center gap-1.5 self-start text-[14px] font-semibold text-accent-ink"
            >
              <Plus className="size-4" aria-hidden />
              선택지 더하기
            </button>
          )}
        </fieldset>
        <label className="flex min-h-12 cursor-pointer items-center justify-between gap-4 rounded-xl bg-surface-2 px-4">
          <span className="text-[15px] font-semibold text-ink">여러 개 고르기</span>
          <input
            type="checkbox"
            role="switch"
            checked={multiple}
            onChange={(e) => setMultiple(e.target.checked)}
            className="size-6 shrink-0 accent-[var(--accent)]"
          />
        </label>
        <p className="text-[13px] text-ink-3">누가 무엇을 골랐는지는 보이지 않고 수만 보여요.</p>
        {error && (
          <p role="alert" className="text-[14px] font-semibold text-danger-ink">
            {error}
          </p>
        )}
      </form>
    </BottomSheet>
  )
}
