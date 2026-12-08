import { useEffect, useId, useRef, useState, type ButtonHTMLAttributes, type ReactNode } from 'react'
import { CircleAlert, LoaderCircle, RefreshCw } from 'lucide-react'
import { buttonClass, type ButtonSize, type ButtonVariant } from './styles'
import { tabKeys } from '../lib/tabKeys'

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant
  size?: ButtonSize
  loading?: boolean
}

export function Button({ variant, size, loading, className = '', children, disabled, ...rest }: ButtonProps) {
  return (
    <button
      type="button"
      className={buttonClass(variant, size, className)}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      {...rest}
    >
      {loading && <LoaderCircle className="size-4 animate-spin" aria-hidden />}
      {children}
    </button>
  )
}

export function Spinner({ label = '불러오는 중' }: { label?: string }) {
  return (
    <div role="status" className="flex items-center justify-center gap-2 py-16 text-ink-3">
      <LoaderCircle className="size-5 animate-spin" aria-hidden />
      <span className="text-sm">{label}</span>
    </div>
  )
}

interface FieldProps {
  label: string
  hint?: ReactNode
  error?: string | null
  optional?: boolean
  children: (props: { id: string; describedBy?: string; invalid: boolean }) => ReactNode
}

export function Field({ label, hint, error, optional, children }: FieldProps) {
  const id = useId()
  const hintId = `${id}-hint`
  const describedBy = error || hint ? hintId : undefined
  return (
    <div className="flex flex-col gap-2">
      <label htmlFor={id} className="flex items-baseline gap-1.5 text-[15px] font-semibold text-ink">
        {label}
        {optional && <span className="text-xs font-medium text-ink-3">선택</span>}
      </label>
      {children({ id, describedBy, invalid: Boolean(error) })}
      {(error || hint) && (
        <p id={hintId} className={`text-sm leading-relaxed ${error ? 'text-danger-ink' : 'text-ink-3'}`}>
          {error ?? hint}
        </p>
      )}
    </div>
  )
}

export function FormError({ message }: { message?: string | null }) {
  if (!message) return null
  return (
    <div role="alert" className="flex items-start gap-2 rounded-xl bg-danger-soft px-4 py-3 text-[15px] text-danger-ink">
      <CircleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
      <span>{message}</span>
    </div>
  )
}

/** 불러오지 못했을 때. action: 다시 시도 대신 갈 곳 (지워진 글이면 목록으로) */
export function ErrorState({ message, onRetry, action }: { message: string; onRetry?: () => void; action?: ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-4 px-6 py-16 text-center">
      <CircleAlert className="size-8 text-ink-3" aria-hidden />
      <p className="text-[15px] text-balance text-ink-2">{message}</p>
      {action}
      {!action && onRetry && (
        <Button variant="secondary" size="sm" onClick={onRetry}>
          <RefreshCw className="size-4" aria-hidden />
          다시 시도
        </Button>
      )}
    </div>
  )
}

export function EmptyState({ title, body, action }: { title: string; body?: ReactNode; action?: ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-3 px-6 py-14 text-center">
      <p className="text-lg font-bold text-balance text-ink">{title}</p>
      {body && <p className="max-w-sm text-[15px] leading-relaxed text-balance text-ink-2">{body}</p>}
      {action && <div className="mt-2">{action}</div>}
    </div>
  )
}

interface SegmentedProps<T extends string> {
  value: T
  onChange: (value: T) => void
  options: { value: T; label: string }[]
  label: string
}

/** 가로로 넘기는 탭에서 더 있는 쪽을 흐리게 (잘린 줄 모르고 끝인 줄 알지 않게) */
const FADE = {
  none: undefined,
  right: 'linear-gradient(to right, #000 calc(100% - 28px), transparent)',
  left: 'linear-gradient(to right, transparent, #000 28px)',
  both: 'linear-gradient(to right, transparent, #000 28px, #000 calc(100% - 28px), transparent)',
} as const

export function Segmented<T extends string>({ value, onChange, options, label }: SegmentedProps<T>) {
  const listRef = useRef<HTMLDivElement>(null)
  const [fade, setFade] = useState<keyof typeof FADE>('none')
  const labels = options.map((o) => o.label).join()
  useEffect(() => {
    const list = listRef.current
    if (!list || typeof ResizeObserver === 'undefined') return
    const update = () => {
      const left = list.scrollLeft > 2
      const right = list.scrollWidth - list.clientWidth - list.scrollLeft > 2
      setFade(left && right ? 'both' : left ? 'left' : right ? 'right' : 'none')
    }
    // 처음 한 번은 관찰을 시작할 때 불린다
    const observer = new ResizeObserver(update)
    observer.observe(list)
    list.addEventListener('scroll', update, { passive: true })
    return () => {
      observer.disconnect()
      list.removeEventListener('scroll', update)
    }
  }, [labels])
  // 고른 탭이 가로 스크롤 밖에 있으면 보이게 민다 (관리 '기록'처럼 끝에 있는 탭을 주소로 열었을 때)
  useEffect(() => {
    const list = listRef.current
    const tab = list?.querySelector<HTMLElement>('[aria-selected="true"]')
    if (!list || !tab) return
    const left = tab.offsetLeft
    const right = left + tab.offsetWidth
    if (left < list.scrollLeft) list.scrollLeft = left - 8
    else if (right > list.scrollLeft + list.clientWidth) list.scrollLeft = right - list.clientWidth + 8
  }, [value])
  return (
    // 탭이 많으면(관리 7개 + 신고 수) 좁은 폰에서 가로로 밀어 본다
    <div
      ref={listRef}
      role="tablist"
      aria-label={label}
      onKeyDown={(e) => tabKeys(e, options.map((o) => o.value), value, onChange)}
      className="relative inline-flex max-w-full overflow-x-auto rounded-xl bg-surface-2 p-1 pb-1.5 shadow-[inset_0_1px_2px_rgb(0_0_0/0.1)]"
      style={{ maskImage: FADE[fade], WebkitMaskImage: FADE[fade] }}
    >
      {options.map((o) => {
        const active = o.value === value
        return (
          <button
            key={o.value}
            type="button"
            role="tab"
            aria-selected={active}
            tabIndex={active ? 0 : -1}
            onClick={() => onChange(o.value)}
            className={`hit h-9 shrink-0 rounded-lg px-3.5 text-sm font-semibold transition-colors ${
              active ? 'bg-surface font-bold text-ink shadow-[0_2px_0_var(--line-strong)]' : 'text-ink-3 hover:text-ink'
            }`}
          >
            {o.label}
          </button>
        )
      })}
    </div>
  )
}
