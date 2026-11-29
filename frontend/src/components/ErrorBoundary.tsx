import { Component, type ErrorInfo, type ReactNode } from 'react'
import { reportError } from '../lib/errorReport'

interface State {
  failed: boolean
}

/** 화면 하나가 그리다 멈추면 흰 화면 대신 다시 불러오기 안내 (오류는 대학원장에게 알린다) */
export class ErrorBoundary extends Component<{ children: ReactNode }, State> {
  state: State = { failed: false }

  static getDerivedStateFromError(): State {
    return { failed: true }
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    reportError(error, info.componentStack ? '화면 그리기' : undefined)
  }

  render() {
    if (!this.state.failed) return this.props.children
    return (
      <div className="flex min-h-dvh flex-col items-center justify-center gap-4 px-6 text-center">
        <span className="flex size-14 items-center justify-center rounded-full bg-accent text-2xl font-black text-on-accent">
          3
        </span>
        <p className="text-[17px] font-bold text-ink">화면을 그리다 문제가 생겼어요</p>
        <p className="text-sm text-ink-3">운영진에게 자동으로 알렸어요. 다시 불러오면 대부분 괜찮아져요.</p>
        <button
          type="button"
          onClick={() => window.location.reload()}
          className="h-12 rounded-xl bg-accent px-6 text-[15px] font-bold text-on-accent"
        >
          다시 불러오기
        </button>
      </div>
    )
  }
}
