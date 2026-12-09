import { Star } from 'lucide-react'
import { usePlaceCollection, useToggleFavoritePlace } from '../api/queries'
import type { PlaceItem } from '../api/types'
import { placeKey } from '../lib/places'
import { useToast } from './toastContext'

/** ★ 단골: 3교시를 열 때 장소 칸 추천 맨 앞에 오고, 가게 모음의 "내 단골"에 모인다 */
export function FavoriteButton({ place }: { place: Pick<PlaceItem, 'name' | 'location' | 'region' | 'placeUrl'> }) {
  const { data } = usePlaceCollection()
  const toggle = useToggleFavoritePlace()
  const toast = useToast()
  if (!data) return null
  const key = placeKey(place.name)
  const on = data.favorites.some((f) => placeKey(f.name) === key)
  return (
    <button
      type="button"
      aria-pressed={on}
      aria-label={on ? `${place.name} 단골에서 빼기` : `${place.name} 단골로 넣기`}
      title={on ? '단골에서 빼기' : '단골로 넣기'}
      disabled={toggle.isPending}
      onClick={() =>
        toggle.mutate(
          { place, on: !on },
          {
            onSuccess: () => toast.show(on ? '단골에서 뺐어요' : '단골로 넣었어요 · 3교시를 열 때 맨 앞에 나와요'),
            onError: (e) => toast.show(e.message, 'error'),
          },
        )
      }
      className={`flex size-11 shrink-0 items-center justify-center rounded-xl transition-colors hover:bg-surface-2 disabled:opacity-60 ${
        on ? 'text-accent-ink' : 'text-ink-3'
      }`}
    >
      <Star className="size-[22px]" fill={on ? 'currentColor' : 'none'} strokeWidth={2} aria-hidden />
    </button>
  )
}
