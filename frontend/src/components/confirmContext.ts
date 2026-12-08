import { createContext, useContext } from 'react'

/** 되돌리기 어려운 일을 하기 전에 묻는 창. body 는 한 줄씩 (• 로 보인다) */
export interface ConfirmOptions {
  title: string
  body?: string[]
  confirmLabel?: string
  cancelLabel?: string
  /** 지우기 · 내보내기처럼 되돌릴 수 없는 일 (빨간 버튼) */
  danger?: boolean
}

/** 예전 window.confirm 글("제목\n\n• 한 줄\n• 한 줄")도 그대로 받는다 */
export type ConfirmFn = (options: ConfirmOptions | string) => Promise<boolean>

export const ConfirmContext = createContext<ConfirmFn | null>(null)

/** "제목\n\n• 한 줄\n• 한 줄" → 제목 · 줄 목록 */
export function parseConfirmText(text: string): ConfirmOptions {
  const [title, ...rest] = text.split('\n\n')
  const body = rest
    .join('\n')
    .split('\n')
    .map((line) => line.replace(/^\s*•\s*/, '').trim())
    .filter(Boolean)
  return { title: title.trim(), body }
}

/**
 * 확인 창 하나로 모은다 (브라우저 기본 창은 사이트 주소가 제목으로 떠서 낯설다).
 * ConfirmProvider 밖(테스트 등)에서는 브라우저 기본 창으로
 */
export function useConfirm(): ConfirmFn {
  const ctx = useContext(ConfirmContext)
  if (ctx) return ctx
  return async (options) => {
    const o = typeof options === 'string' ? parseConfirmText(options) : options
    return window.confirm([o.title, ...(o.body ?? []).map((l) => `• ${l}`)].join('\n'))
  }
}
