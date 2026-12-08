import { useCallback, useEffect, useId, useRef, useState, type ReactNode } from 'react'
import { ConfirmContext, type ConfirmFn, type ConfirmOptions, parseConfirmText } from './confirmContext'
import { buttonClass } from './styles'

interface Pending extends ConfirmOptions {
  resolve: (ok: boolean) => void
}

/** 앱 전체의 확인 창 (아래에서 올라오는 창, 넓은 화면에서는 가운데). 한 번에 하나 */
export function ConfirmProvider({ children }: { children: ReactNode }) {
  const [pending, setPending] = useState<Pending | null>(null)

  const confirm = useCallback<ConfirmFn>(
    (options) =>
      new Promise<boolean>((resolve) => {
        const o = typeof options === 'string' ? parseConfirmText(options) : options
        setPending((current) => {
          current?.resolve(false) // 앞의 창은 아니오로 닫는다
          return { ...o, resolve }
        })
      }),
    [],
  )

  return (
    <ConfirmContext.Provider value={confirm}>
      {children}
      {pending && (
        <ConfirmDialog
          key={pending.title}
          options={pending}
          onDone={(ok) => {
            pending.resolve(ok)
            setPending(null)
          }}
        />
      )}
    </ConfirmContext.Provider>
  )
}

function ConfirmDialog({ options, onDone }: { options: ConfirmOptions; onDone: (ok: boolean) => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  /** 닫힐 때 넘길 답 (X · 바깥 · 뒤로·ESC 는 아니오) */
  const answer = useRef(false)

  useEffect(() => {
    const dialog = ref.current
    if (dialog && !dialog.open) dialog.showModal()
  }, [])

  const close = (ok: boolean) => {
    answer.current = ok
    ref.current?.close()
  }

  return (
    <dialog
      ref={ref}
      onClose={() => onDone(answer.current)}
      onClick={(e) => {
        if (e.target === ref.current) close(false)
      }}
      aria-labelledby={titleId}
      data-confirm
      className="sheet-up mx-auto mt-auto mb-0 w-full max-w-md rounded-t-[26px] border border-line bg-surface p-0 text-ink backdrop:bg-black/50 sm:mb-auto sm:rounded-3xl"
    >
      <div className="px-5 pt-5 pb-[calc(16px+env(safe-area-inset-bottom))] sm:pb-5">
        <h2 id={titleId} className="text-[19px] leading-snug font-extrabold tracking-[-0.02em]">
          {options.title}
        </h2>
        {options.body && options.body.length > 0 && (
          <ul className="mt-2.5 flex flex-col gap-1.5 text-[15px] leading-relaxed text-ink-2">
            {options.body.map((line) => (
              <li key={line} className="flex gap-2">
                <span aria-hidden className="text-ink-3">
                  •
                </span>
                <span>{line}</span>
              </li>
            ))}
          </ul>
        )}
        <div className="mt-5 grid grid-cols-2 gap-2.5">
          <button type="button" onClick={() => close(false)} className={buttonClass('secondary', 'lg')}>
            {options.cancelLabel ?? '아니요'}
          </button>
          <button
            type="button"
            // 되돌릴 수 없는 일이 아니면 '네'에 먼저 손이 가게
            autoFocus={!options.danger}
            data-confirm-ok
            onClick={() => close(true)}
            className={buttonClass(options.danger ? 'danger' : 'primary', 'lg')}
          >
            {options.confirmLabel ?? '네'}
          </button>
        </div>
      </div>
    </dialog>
  )
}
