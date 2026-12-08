import { useState } from 'react'
import { Link } from 'react-router'
import { BellRing, X } from 'lucide-react'
import { enableWebPush, webPushState } from '../lib/webPush'
import { cardClass } from './styles'

const CLOSED_KEY = 'anam3.pushPrompt'

function wasClosed(): boolean {
  try {
    return localStorage.getItem(CLOSED_KEY) === 'closed'
  } catch {
    return false
  }
}

/**
 * 홈 위 "알림 받기" 안내 (브라우저만, 앱 출시 전까지 알림을 받는 유일한 길).
 * 아직 묻지 않은 브라우저 · 홈 화면에 추가 안 한 아이폰에게만, 닫으면 다시 안 띄운다.
 */
export function PushPromptCard() {
  const [state, setState] = useState(webPushState)
  const [closed, setClosed] = useState(wasClosed)
  const [busy, setBusy] = useState(false)
  if (closed || (state !== 'default' && state !== 'ios-install')) return null

  function close() {
    try {
      localStorage.setItem(CLOSED_KEY, 'closed')
    } catch {
      // 저장이 안 되는 브라우저: 이번에만 닫는다
    }
    setClosed(true)
  }

  async function turnOn() {
    setBusy(true)
    try {
      setState(await enableWebPush())
    } catch {
      setState(webPushState())
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className={`${cardClass} mb-4 flex items-start gap-3 px-4 py-3.5`} aria-label="알림 받기">
      <BellRing className="mt-0.5 size-5 shrink-0 text-accent-ink" aria-hidden />
      <div className="min-w-0 flex-1">
        <p className="text-[15px] font-bold text-ink">성사 · 새 3교시 알림 받기</p>
        {state === 'ios-install' ? (
          <p className="mt-0.5 text-[13px] leading-snug text-ink-3">
            아이폰은 사파리 공유 버튼 › <b className="font-semibold text-ink-2">홈 화면에 추가</b> 후, 홈 화면에서 열어{' '}
            <Link to="/me#push-settings" className="hit font-semibold text-accent-ink underline underline-offset-2">
              내 정보
            </Link>
            에서 켜요
          </p>
        ) : (
          <>
            <p className="mt-0.5 text-[13px] leading-snug text-ink-3">앱 없이 이 브라우저로 바로 알려 드려요</p>
            <button
              type="button"
              onClick={turnOn}
              disabled={busy}
              className="mt-2 rounded-lg bg-accent px-3 py-2 text-[13px] font-bold text-on-accent disabled:opacity-60"
            >
              알림 켜기
            </button>
          </>
        )}
      </div>
      <button type="button" onClick={close} aria-label="닫기" className="hit -mt-1 -mr-1 shrink-0 p-1 text-ink-3">
        <X className="size-4" aria-hidden />
      </button>
    </section>
  )
}
