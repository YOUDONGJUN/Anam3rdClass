import { useState } from 'react'
import { MapPin } from 'lucide-react'
import { useChangePlace } from '../../api/queries'
import { placeLabel, splitPlacePaste } from '../../lib/map'
import type { PlaceValue } from '../../lib/places'
import { BottomSheet } from '../BottomSheet'
import { PlacePicker } from '../PlacePicker'
import { Button } from '../ui'

/**
 * 1차 장소 바꿔 확정하기 (연 사람): 톡방에서 이야기한 장소를 찾아 고르거나 그대로 쓴다.
 * 확정하면 참여자에게 "장소가 바뀌었어요" 알림이 가고 톡방에 안내 줄이 남는다
 */
export function PlaceSheet({
  meetupId,
  current,
  initial,
  onClose,
  onDone,
}: {
  meetupId: number
  /** 지금 장소 */
  current: string
  /** 메시지에서 가져온 장소 이름 (없으면 빈칸) */
  initial: string
  onClose: () => void
  onDone: (place: string) => void
}) {
  // 메시지에 지도 링크가 있으면 링크는 따로, 장소 칸에는 이름만
  const [value, setValue] = useState<PlaceValue>(() => {
    const split = splitPlacePaste(initial)
    return split
      ? { place: split.name, location: null, region: null, url: split.url }
      : { place: initial.slice(0, 60), location: null, region: null, url: null }
  })
  const change = useChangePlace()
  const typed = value.place.trim()
  const ready = typed.length > 0 && (typed !== current || value.location !== null || !!value.url)

  function submit() {
    if (!ready || change.isPending) return
    change.mutate(
      { id: meetupId, place: typed, location: value.location, region: value.region, placeUrl: value.url ?? null },
      { onSuccess: () => onDone(typed) },
    )
  }

  return (
    <BottomSheet
      title="1차 장소 바꾸기"
      onClose={onClose}
      footer={
        <Button size="lg" className="w-full" disabled={!ready} loading={change.isPending} onClick={submit}>
          <MapPin className="size-5" aria-hidden />
          이 장소로 확정
        </Button>
      }
    >
      <div className="flex flex-col gap-4">
        <p className="rounded-xl bg-surface-2 px-3.5 py-2.5 text-[14px] text-ink-2">
          지금 장소 <span className="font-bold [overflow-wrap:anywhere] text-ink">{placeLabel(current)}</span>
        </p>
        <div className="flex flex-col gap-1.5">
          <label htmlFor="place-change" className="text-[14px] font-semibold text-ink">
            바꿀 장소
          </label>
          <PlacePicker id="place-change" value={value} onChange={setValue} placeholder="가게 이름으로 찾기" withLink />
        </div>
        <p className="text-[13px] leading-relaxed text-ink-3">
          확정하면 함께하는 원우에게 알림이 가고, 톡방에 &lsquo;장소를 확정했어요&rsquo;가 남아요. 3교시 정보의 장소도 바로 바뀌어요.
        </p>
        {change.error && (
          <p role="alert" className="text-[14px] font-semibold text-danger-ink">
            {change.error.message}
          </p>
        )}
      </div>
    </BottomSheet>
  )
}
