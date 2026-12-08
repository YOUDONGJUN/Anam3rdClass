import { useState, type FormEvent } from 'react'
import { MessageCircleQuestion, Trash2 } from 'lucide-react'
import { useQuestionAction, useQuestions } from '../api/queries'
import type { MeetupDetail, MeetupQuestion } from '../api/types'
import { formatRelative } from '../lib/time'
import { useNow } from '../lib/hooks'
import { LinkifiedText } from './LinkifiedText'
import { PersonName } from './PersonName'
import { Button } from './ui'
import { cardClass, inputClass } from './styles'
import { useToast } from './toastContext'
import { useConfirm } from './confirmContext'

const ASK_MAX = 200
const ANSWER_MAX = 300

function AnswerForm({ meetupId, q, onDone }: { meetupId: number; q: MeetupQuestion; onDone: () => void }) {
  const action = useQuestionAction(meetupId)
  const toast = useToast()
  const [text, setText] = useState(q.answer ?? '')
  function submit(e: FormEvent) {
    e.preventDefault()
    if (!text.trim()) return
    action.mutate(
      { kind: 'answer', id: q.id, answer: text.trim() },
      { onSuccess: onDone, onError: (err) => toast.show(err.message, 'error') },
    )
  }
  return (
    <form onSubmit={submit} className="mt-2 flex flex-col gap-2">
      <textarea
        aria-label="답"
        value={text}
        maxLength={ANSWER_MAX}
        rows={2}
        onChange={(e) => setText(e.target.value)}
        className={`${inputClass} h-auto min-h-20 py-3 leading-relaxed`}
        placeholder="모두에게 보이는 답이에요"
      />
      <div className="flex justify-end gap-2">
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>
          취소
        </Button>
        <Button type="submit" size="sm" disabled={!text.trim() || action.isPending}>
          답하기
        </Button>
      </div>
    </form>
  )
}

function QuestionItem({ meetupId, q, canAnswer, now }: { meetupId: number; q: MeetupQuestion; canAnswer: boolean; now: Date }) {
  const action = useQuestionAction(meetupId)
  const toast = useToast()
  const confirm = useConfirm()
  const [answering, setAnswering] = useState(false)
  return (
    <li className="flex min-w-0 flex-col gap-1.5 py-3.5">
      <div className="flex min-w-0 items-start gap-2">
        <span className="mt-0.5 shrink-0 rounded-md bg-surface-2 px-1.5 text-[12px] font-extrabold text-ink-2" aria-hidden>
          Q
        </span>
        <div className="min-w-0 flex-1">
          <p className="text-[15px] leading-relaxed whitespace-pre-wrap text-ink [overflow-wrap:anywhere]">
            <LinkifiedText text={q.body} />
          </p>
          <p className="mt-0.5 flex flex-wrap items-center gap-x-1.5 text-[12px] text-ink-3">
            <PersonName person={q.asker} showMe />
            <span aria-hidden>·</span>
            <span>{formatRelative(q.createdAt, now)}</span>
          </p>
        </div>
        {q.canDelete && (
          <button
            type="button"
            className="hit -mr-1 shrink-0 rounded-lg p-1.5 text-ink-3 hover:bg-surface-2 hover:text-ink"
            aria-label="질문 지우기"
            onClick={async () => {
              if (!(await confirm('이 질문을 지울까요?'))) return
              action.mutate({ kind: 'delete', id: q.id }, { onError: (e) => toast.show(e.message, 'error') })
            }}
          >
            <Trash2 className="size-4" aria-hidden />
          </button>
        )}
      </div>
      {q.answer && !answering && (
        <div className="ml-7 flex min-w-0 items-start gap-2 rounded-xl bg-surface-2 px-3 py-2.5">
          <span className="mt-0.5 shrink-0 rounded-md bg-accent px-1.5 text-[12px] font-extrabold text-on-accent" aria-hidden>
            A
          </span>
          <p className="min-w-0 text-[15px] leading-relaxed whitespace-pre-wrap text-ink [overflow-wrap:anywhere]">
            <span className="sr-only">연 사람의 답: </span>
            <LinkifiedText text={q.answer} />
          </p>
        </div>
      )}
      {canAnswer && !answering && (
        <button
          type="button"
          className="hit ml-7 self-start text-[13px] font-semibold text-accent-ink underline underline-offset-2"
          onClick={() => setAnswering(true)}
        >
          {q.answer ? '답 고치기' : '답하기'}
        </button>
      )}
      {answering && (
        <div className="ml-7">
          <AnswerForm meetupId={meetupId} q={q} onDone={() => setAnswering(false)} />
        </div>
      )}
    </li>
  )
}

/** 참여 전 질문: "늦게 가도 돼요?"처럼 참여하기 전에 연 사람에게 묻는다. 묻는 사람 이름은 가려진다 */
export function QuestionsCard({ m }: { m: MeetupDetail }) {
  const questions = useQuestions(m.id)
  const action = useQuestionAction(m.id)
  const toast = useToast()
  const now = useNow()
  const [text, setText] = useState('')
  const data = questions.data
  if (!data) return null
  if (data.items.length === 0 && !data.canAsk) return null

  function submit(e: FormEvent) {
    e.preventDefault()
    const body = text.trim()
    if (!body) return
    action.mutate(
      { kind: 'ask', body },
      {
        onSuccess: () => {
          setText('')
          toast.show('물어봤어요. 답이 오면 알려 드릴게요')
        },
        onError: (err) => toast.show(err.message, 'error'),
      },
    )
  }

  return (
    <section id="questions" className={`${cardClass} scroll-mt-20 px-5 py-5`} aria-labelledby="questions-title">
      <h2 id="questions-title" className="flex items-center gap-2 text-[17px] font-extrabold text-ink">
        <MessageCircleQuestion className="size-5 text-ink-3" aria-hidden />
        궁금한 점
        {data.items.length > 0 && <span className="tabular text-accent-ink">{data.items.length}</span>}
      </h2>
      <p className="mt-1 text-[13px] leading-snug text-ink-3">
        참여하기 전에 연 사람에게 물어보세요. 모두에게 보이고, 묻는 사람 이름은 가려져요.
      </p>
      {data.items.length > 0 && (
        <ul className="mt-2 divide-y divide-line">
          {data.items.map((q) => (
            <QuestionItem key={q.id} meetupId={m.id} q={q} canAnswer={data.canAnswer} now={now} />
          ))}
        </ul>
      )}
      {data.canAsk && (
        <form onSubmit={submit} className="mt-3 flex flex-col gap-2">
          <label htmlFor="ask" className="sr-only">
            연 사람에게 물어보기
          </label>
          <textarea
            id="ask"
            value={text}
            maxLength={ASK_MAX}
            rows={2}
            onChange={(e) => setText(e.target.value)}
            placeholder="예: 늦게 가도 돼요? · 회비는 얼마쯤이에요?"
            className={`${inputClass} h-auto min-h-20 py-3 leading-relaxed`}
          />
          <div className="flex items-center justify-between gap-3">
            <span className="tabular text-[12px] text-ink-3">
              {text.length}/{ASK_MAX}
            </span>
            <Button type="submit" size="sm" disabled={!text.trim() || action.isPending}>
              물어보기
            </Button>
          </div>
        </form>
      )}
    </section>
  )
}
