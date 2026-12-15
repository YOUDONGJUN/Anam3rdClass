import { useEffect, useRef } from 'react'
import { Link, useParams, useSearchParams } from 'react-router'
import { CircleCheck } from 'lucide-react'
import { useCheckIn } from '../api/queries'
import { ErrorState, Spinner } from '../components/ui'
import { buttonClass, cardClass } from '../components/styles'
import { linkCode } from '../lib/checkin'

/** 연 사람 폰의 체크인 QR을 카메라로 찍으면 여기로 온다 (/meetups/12/checkin?c=0427) */
export function CheckinLinkPage() {
  const id = Number(useParams().id)
  const [params] = useSearchParams()
  const code = linkCode(params.get('c'))
  const checkIn = useCheckIn(id)
  const { mutate } = checkIn
  const sent = useRef(false)

  useEffect(() => {
    if (code && !sent.current) {
      sent.current = true
      mutate(code)
    }
  }, [code, mutate])

  const back = (
    <Link to={`/meetups/${id}`} replace className={buttonClass('primary', 'md')}>
      3교시 보기
    </Link>
  )

  return (
    <div className="max-w-md">
      <div className={cardClass}>
        {!code ? (
          <ErrorState message="QR을 다시 찍거나 3교시 화면에서 숫자를 넣어 주세요" action={back} />
        ) : checkIn.isError ? (
          <ErrorState message={checkIn.error.message} action={back} />
        ) : checkIn.isSuccess ? (
          <div className="flex flex-col items-center gap-3 px-6 py-14 text-center">
            <CircleCheck className="size-12 text-ok-ink" aria-hidden />
            <p className="text-xl font-extrabold text-ink">체크인했어요</p>
            <p className="text-[15px] text-ink-2">즐거운 3교시 보내세요!</p>
            <div className="mt-2">{back}</div>
          </div>
        ) : (
          <Spinner label="체크인하는 중" />
        )}
      </div>
    </div>
  )
}
