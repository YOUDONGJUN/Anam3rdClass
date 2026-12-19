import { ChevronLeft } from 'lucide-react'
import { useNavigate } from 'react-router'
import { goBack, inAppDepth } from '../lib/backNav'
import { confirmLeave } from '../lib/leaveGuard'

interface Props {
  /** 앞 화면이 없을 때(공유 링크 · 새로고침으로 바로 들어옴) 갈 곳 */
  fallback: string
  /** 앞 화면이 없을 때 이름 ('공지 목록'). 앞 화면이 있으면 label */
  fallbackLabel?: string
  /** 앞 화면이 있을 때 이름 (기본 '뒤로') */
  label?: string
  /** board: 안내판(어두운 머리) 위 — 3교시 상세 */
  tone?: 'plain' | 'board'
  /** 아이콘만 (톡방 머리) */
  iconOnly?: boolean
  className?: string
}

/**
 * 모든 화면의 [뒤로] 버튼. 앞 화면으로 가고, 없으면 fallback 으로 바꿔 끼운다 (lib/backNav.ts).
 * 쓰던 내용이 있으면 먼저 묻는다
 */
export function BackButton({ fallback, fallbackLabel = '뒤로', label = '뒤로', tone = 'plain', iconOnly = false, className = '' }: Props) {
  const navigate = useNavigate()
  const text = inAppDepth() > 0 ? label : fallbackLabel
  const onClick = () => {
    if (confirmLeave()) goBack(navigate, fallback)
  }
  if (iconOnly) {
    return (
      <button
        type="button"
        onClick={onClick}
        aria-label={text}
        className={`flex size-11 shrink-0 items-center justify-center rounded-lg text-ink-2 hover:bg-surface-2 hover:text-ink ${className}`}
      >
        <ChevronLeft className="size-6" aria-hidden />
      </button>
    )
  }
  const toneClass =
    tone === 'board'
      ? 'text-on-board-2 hover:text-on-board lg:-ml-2 lg:text-ink-2 lg:hover:text-ink'
      : '-ml-2 text-ink-2 hover:text-ink'
  return (
    <button
      type="button"
      onClick={onClick}
      className={`inline-flex h-11 items-center gap-1 rounded-lg px-2 text-[15px] font-semibold ${toneClass} ${className}`}
    >
      <ChevronLeft className="size-5" aria-hidden />
      {text}
    </button>
  )
}
