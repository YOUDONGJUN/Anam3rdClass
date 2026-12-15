import { useEffect, useState, type FormEvent } from 'react'
import { CircleCheck, QrCode } from 'lucide-react'
import { useCheckIn, useCheckinCode } from '../api/queries'
import type { MeetupDetail } from '../api/types'
import { BottomSheet } from './BottomSheet'
import { Button, ErrorState, FormError, Spinner } from './ui'
import { cardClass, inputClass } from './styles'
import { useToast } from './toastContext'
import { checkinLink } from '../lib/checkin'

/**
 * 현장 체크인 (모이기 30분 전 ~ 모인 뒤 3시간, 성사된 3교시를 함께하기로 한 원우에게만).
 * 연 사람: QR · 4자리 숫자 띄우기. 원우: 숫자 넣기 (QR은 폰 카메라로 찍는다)
 */
export function CheckinCard({ m }: { m: MeetupDetail }) {
  const [showing, setShowing] = useState(false)
  const c = m.checkin
  if (!c?.open) return null

  if (m.hosting) {
    return (
      <section className={`${cardClass} flex items-center gap-4 px-5 py-4`}>
        <span className="flex size-11 shrink-0 items-center justify-center rounded-full bg-board text-on-board">
          <QrCode className="size-5" aria-hidden />
        </span>
        <div className="min-w-0 flex-1">
          <h2 className="font-bold text-ink">현장 체크인</h2>
          <p className="text-sm text-ink-3">
            {c.count}/{m.participantCount}명 체크인 · 원우가 QR을 찍거나 숫자를 넣어요
          </p>
        </div>
        <Button size="sm" onClick={() => setShowing(true)}>
          QR 띄우기
        </Button>
        {showing && <HostCheckinSheet m={m} onClose={() => setShowing(false)} />}
      </section>
    )
  }

  if (c.checkedIn) {
    return (
      <section className={`${cardClass} flex items-center gap-3 px-5 py-4`}>
        <CircleCheck className="size-6 shrink-0 text-ok-ink" aria-hidden />
        <p className="text-[15px] font-semibold text-ink">
          체크인했어요 <span className="font-medium text-ink-3">· {c.count}명이 왔어요</span>
        </p>
      </section>
    )
  }

  return <CodeEntry meetupId={m.id} />
}

function CodeEntry({ meetupId }: { meetupId: number }) {
  const [code, setCode] = useState('')
  const checkIn = useCheckIn(meetupId)
  const toast = useToast()

  function submit(e: FormEvent) {
    e.preventDefault()
    checkIn.mutate(code, {
      onSuccess: () => toast.show('체크인했어요', 'ok'),
    })
  }

  return (
    <section className={`${cardClass} px-5 py-4`}>
      <h2 className="font-bold text-ink">현장 체크인</h2>
      <p className="mt-0.5 text-sm text-ink-3">
        도착했으면 연 사람 폰의 QR을 카메라로 찍거나, 아래에 4자리 숫자를 넣어 주세요.
      </p>
      <form onSubmit={submit} className="mt-3 flex gap-2">
        <input
          aria-label="체크인 숫자 4자리"
          inputMode="numeric"
          autoComplete="one-time-code"
          pattern="[0-9]*"
          maxLength={4}
          placeholder="0000"
          className={`${inputClass} min-w-0 flex-1 text-center text-lg font-bold tracking-[0.4em] tabular-nums`}
          value={code}
          onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 4))}
        />
        <Button type="submit" disabled={code.length !== 4} loading={checkIn.isPending}>
          체크인
        </Button>
      </form>
      {checkIn.error && (
        <div className="mt-3">
          <FormError message={checkIn.error.message} />
        </div>
      )}
    </section>
  )
}

function HostCheckinSheet({ m, onClose }: { m: MeetupDetail; onClose: () => void }) {
  const code = useCheckinCode(m.id, true)
  const data = code.data
  const [svg, setSvg] = useState<string | null>(null)
  const [now, setNow] = useState(() => Date.now())

  useEffect(() => {
    const t = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(t)
  }, [])

  const link = data ? checkinLink(window.location.origin, m.id, data.code) : null
  useEffect(() => {
    if (!link) return
    let alive = true
    import('uqr').then(({ renderSVG }) => {
      if (alive) setSvg(renderSVG(link, { border: 2 }))
    })
    return () => {
      alive = false
    }
  }, [link])

  const left = data ? Math.max(0, Math.ceil((new Date(data.expiresAt).getTime() - now) / 1000)) : 0
  // 바뀔 때가 지났는데 아직 새 숫자를 못 받았으면 바로 받는다
  const { refetch } = code
  useEffect(() => {
    if (data && left === 0) refetch()
  }, [data, left, refetch])

  return (
    <BottomSheet title="현장 체크인" onClose={onClose}>
      {code.isPending ? (
        <Spinner />
      ) : code.isError ? (
        <ErrorState message={code.error.message} onRetry={() => code.refetch()} />
      ) : (
        <div className="flex flex-col items-center gap-4 px-5 pt-2 pb-6 text-center">
          {/* QR은 어두운 화면에서도 흰 바탕에 검은 점이어야 잘 찍힌다 */}
          <div
            role="img"
            aria-label="체크인 QR"
            className="size-60 rounded-2xl bg-white p-2 [&>svg]:size-full"
            dangerouslySetInnerHTML={svg ? { __html: svg } : undefined}
          />
          <div>
            <p className="text-[13px] font-semibold text-ink-3">숫자로 넣을 때</p>
            <p className="text-[44px] leading-tight font-black tracking-[0.18em] text-ink tabular-nums">{data!.code}</p>
          </div>
          <div className="w-full max-w-60">
            <div className="h-1.5 overflow-hidden rounded-full bg-surface-2" aria-hidden>
              <div
                className="h-full rounded-full bg-accent transition-[width] duration-1000 ease-linear"
                style={{ width: `${(left / 30) * 100}%` }}
              />
            </div>
            <p className="mt-1.5 text-[13px] text-ink-3">{left}초 뒤에 바뀌어요</p>
          </div>
          <p className="text-[15px] font-bold text-ink">
            {data!.checkedIn}/{data!.total}명 체크인
          </p>
          <p className="text-sm text-balance text-ink-3">
            원우가 폰 카메라로 QR을 찍거나, 앱의 이 3교시 화면에서 숫자를 넣으면 돼요.
          </p>
        </div>
      )}
    </BottomSheet>
  )
}
