import { useCallback, useMemo, useRef, useState, type ReactNode } from 'react'
import { CircleAlert, Check } from 'lucide-react'
import { ToastContext, type ToastAction, type ToastApi, type ToastTone } from './toastContext'

interface Toast {
  id: number
  message: string
  tone: ToastTone
  action?: ToastAction
}

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<Toast[]>([])
  const nextId = useRef(1)

  const show = useCallback<ToastApi['show']>((message, tone = 'default', action) => {
    const id = nextId.current++
    setToasts((list) => [...list.slice(-2), { id, message, tone, action }])
    // 누를 버튼이 있으면 누를 틈을 조금 더 준다
    window.setTimeout(
      () => setToasts((list) => list.filter((t) => t.id !== id)),
      tone === 'error' ? 5500 : action ? 6000 : 3200,
    )
  }, [])

  const api = useMemo(() => ({ show }), [show])

  return (
    <ToastContext.Provider value={api}>
      {children}
      <div
        aria-live="polite"
        className="pointer-events-none fixed inset-x-0 bottom-[calc(var(--toast-bottom,96px)+env(safe-area-inset-bottom))] z-50 flex flex-col items-center gap-2 px-4 lg:bottom-8"
      >
        {/* 화면 위쪽(뒤로 버튼)을 덮지 않게 아래에 띄운다. 아래 고정 막대가 있는 화면은 그 위로 올린다 (useRaisedToasts).
            버튼이 없는 메시지는 눌러도 뒤의 버튼이 눌린다 */}
        {toasts.map((t) => (
          <div
            key={t.id}
            className={`toast-in flex max-w-md items-center gap-2.5 rounded-xl bg-board py-3 pl-4 text-[15px] font-medium text-on-board shadow-[0_8px_24px_-6px_rgb(0_0_0/0.35)] ${t.action ? 'pointer-events-auto pr-2' : 'pr-4'}`}
          >
            {t.tone === 'ok' && <Check className="size-4 shrink-0 text-ok" strokeWidth={3} aria-hidden />}
            {t.tone === 'error' && <CircleAlert className="size-4 shrink-0 text-danger" aria-hidden />}
            <span>{t.message}</span>
            {t.action && (
              <button
                type="button"
                onClick={() => {
                  t.action?.onClick()
                  setToasts((list) => list.filter((x) => x.id !== t.id))
                }}
                className="ml-1 h-9 shrink-0 rounded-lg bg-accent px-3 text-sm font-bold text-on-accent"
              >
                {t.action.label}
              </button>
            )}
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  )
}
