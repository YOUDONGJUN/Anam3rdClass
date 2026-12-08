import { createContext, useContext, useEffect } from 'react'

export type ToastTone = 'default' | 'ok' | 'error'

/** 알림 메시지 안의 버튼 하나 (예: 참여한 뒤 "톡방 가기") */
export interface ToastAction {
  label: string
  onClick: () => void
}

export interface ToastApi {
  show: (message: string, tone?: ToastTone, action?: ToastAction) => void
}

export const ToastContext = createContext<ToastApi | null>(null)

export function useToast(): ToastApi {
  const ctx = useContext(ToastContext)
  if (!ctx) throw new Error('ToastProvider 안에서만 쓸 수 있어요')
  return ctx
}

/**
 * 화면 아래에 고정 막대(상세의 행동 바 · 톡방 입력창)가 있는 동안 알림 메시지를 그 위로 올린다.
 * px: 화면 아래에서 띄울 높이 (0 이면 기본 자리)
 */
export function useRaisedToasts(px: number) {
  useEffect(() => {
    if (px <= 0) return
    const root = document.documentElement
    root.style.setProperty('--toast-bottom', `${Math.round(px)}px`)
    return () => {
      root.style.removeProperty('--toast-bottom')
    }
  }, [px])
}
