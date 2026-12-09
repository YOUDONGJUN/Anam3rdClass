import { useState } from 'react'
import { ChevronRight, MapPin, Star } from 'lucide-react'
import { usePlaceCollection } from '../api/queries'
import type { PlaceItem } from '../api/types'
import { regionShort } from '../lib/alertFilter'
import type { PlaceValue } from '../lib/places'
import { BottomSheet } from './BottomSheet'
import { EmptyState, ErrorState, Segmented, Spinner } from './ui'

type Tab = 'mine' | 'school'

/** 3교시 열기의 장소 칸: 가게 모음(내 단골 · 자주 간 곳)에서 골라 채운다 */
export function PlaceCollectionSheet({ onPick, onClose }: { onPick: (v: PlaceValue) => void; onClose: () => void }) {
  const collection = usePlaceCollection()
  const data = collection.data
  // 단골이 있으면 단골부터
  const [tab, setTab] = useState<Tab | null>(null)
  const shown: Tab = tab ?? (data && data.favorites.length > 0 ? 'mine' : 'school')
  const list = data ? (shown === 'mine' ? data.favorites : data.places) : []

  const pick = (p: PlaceItem) => {
    onPick({ place: p.name, location: p.location, region: p.region, url: p.placeUrl })
    onClose()
  }

  return (
    <BottomSheet title="가게 모음에서 고르기" onClose={onClose}>
      {collection.isPending ? (
        <Spinner />
      ) : collection.isError ? (
        <ErrorState message={collection.error.message} onRetry={() => collection.refetch()} />
      ) : (
        <div className="flex flex-col gap-4">
          <Segmented<Tab>
            label="가게 모음"
            value={shown}
            onChange={setTab}
            options={[
              { value: 'mine', label: `내 단골 ${data!.favorites.length}` },
              { value: 'school', label: `자주 간 곳 ${data!.places.length}` },
            ]}
          />
          {list.length === 0 ? (
            <EmptyState
              title={shown === 'mine' ? '아직 단골이 없어요' : '아직 모인 곳이 없어요'}
              body={shown === 'mine' ? '3교시 상세의 장소 옆 ★를 누르면 단골로 모여요.' : undefined}
            />
          ) : (
            <ul className="flex flex-col divide-y divide-line">
              {list.map((p) => (
                <li key={p.name}>
                  <button
                    type="button"
                    onClick={() => pick(p)}
                    className="flex min-h-14 w-full items-center gap-3 py-2.5 text-left transition-colors hover:bg-surface-2"
                  >
                    {p.favorite ? (
                      <Star className="size-5 shrink-0 text-accent-ink" fill="currentColor" aria-label="단골" />
                    ) : (
                      <MapPin className="size-5 shrink-0 text-ink-3" aria-hidden />
                    )}
                    <span className="min-w-0 flex-1">
                      <span className="block text-[15px] font-bold [overflow-wrap:anywhere] text-ink">{p.name}</span>
                      <span className="block text-[13px] text-ink-3">
                        {[
                          p.region ? regionShort(p.region) : null,
                          p.meetups > 0 ? `${p.meetups}번 모임` : '아직 모인 적 없음',
                          p.goodPercent !== null ? `좋았어요 ${p.goodPercent}%` : null,
                        ]
                          .filter(Boolean)
                          .join(' · ')}
                      </span>
                    </span>
                    <ChevronRight className="size-4 shrink-0 text-ink-3" aria-hidden />
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </BottomSheet>
  )
}
