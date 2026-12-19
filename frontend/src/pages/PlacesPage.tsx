import { useState } from 'react'
import { useNavigate } from 'react-router'
import { ArrowUpRight, MapPin, Plus } from 'lucide-react'
import { usePlaceCollection } from '../api/queries'
import type { PlaceItem } from '../api/types'
import { BackButton } from '../components/BackButton'
import { FavoriteButton } from '../components/FavoriteButton'
import { MapPickSheet } from '../components/PlaceCard'
import { EmptyState, ErrorState, Segmented, Spinner } from '../components/ui'
import { buttonClass, cardClass } from '../components/styles'
import { regionShort } from '../lib/alertFilter'
import { MAP_SITE, mapSiteOf } from '../lib/map'
import type { PlaceValue } from '../lib/places'
import { formatDate } from '../lib/time'

type Tab = 'school' | 'mine'

/** 3교시 열기 화면으로 이 가게를 들고 간다 (장소 칸이 채워진다) */
export interface PlacePickState {
  place: PlaceValue
}

/** 가게 모음: 우리 학교 원우들이 실제로 모였던 곳 (횟수 · 후기) · 내 단골 */
export function PlacesPage() {
  const collection = usePlaceCollection()
  const [tab, setTab] = useState<Tab>('school')
  const data = collection.data
  const list = data ? (tab === 'school' ? data.places : data.favorites) : []

  return (
    <div className="max-w-2xl">
      {/* 내 정보에서 들어오는 화면 — 하단 메뉴에 없어서 돌아갈 길을 둔다 */}
      <BackButton fallback="/me" fallbackLabel="내 정보" className="mb-3" />
      <div className="mb-6">
        <h1 className="text-[28px] leading-tight font-extrabold tracking-[-0.03em] text-ink">가게 모음</h1>
        <p className="mt-1 text-[15px] text-ink-2">
          우리 학교 원우들이 1년 동안 실제로 모였던 곳이에요. ★를 누르면 단골로 모이고, 3교시를 열 때 장소 칸 맨 앞에
          나와요.
        </p>
      </div>

      {collection.isPending ? (
        <Spinner />
      ) : collection.isError ? (
        <ErrorState message={collection.error.message} onRetry={() => collection.refetch()} />
      ) : (
        <>
          <div className="mb-4">
            <Segmented<Tab>
              label="가게 모음"
              value={tab}
              onChange={setTab}
              options={[
                { value: 'school', label: `자주 간 곳 ${data!.places.length}` },
                { value: 'mine', label: `내 단골 ${data!.favorites.length}` },
              ]}
            />
          </div>
          {list.length === 0 ? (
            <div className={cardClass}>
              {tab === 'school' ? (
                <EmptyState title="아직 모인 곳이 없어요" body="성사돼서 모임 시간이 지난 3교시의 장소가 여기 모여요." />
              ) : (
                <EmptyState
                  title="아직 단골이 없어요"
                  body="자주 간 곳이나 3교시 상세의 장소 옆 ★를 누르면 단골로 모여요."
                />
              )}
            </div>
          ) : (
            <ul className="flex flex-col gap-3">
              {list.map((p) => (
                <PlaceRow key={p.name} p={p} />
              ))}
            </ul>
          )}
        </>
      )}
    </div>
  )
}

function PlaceRow({ p }: { p: PlaceItem }) {
  const navigate = useNavigate()
  const [picking, setPicking] = useState(false)
  const site = mapSiteOf(p.placeUrl)
  const meta = [
    p.region ? regionShort(p.region) : null,
    p.meetups > 0 ? `${p.meetups}번 모임` : '아직 모인 적 없음',
    p.lastMetAt ? `마지막 ${formatDate(p.lastMetAt)}` : null,
  ].filter(Boolean)
  const open = () => {
    const state: PlacePickState = {
      place: { place: p.name, location: p.location, region: p.region, url: p.placeUrl },
    }
    navigate('/meetups/new', { state })
  }

  return (
    <li className={`${cardClass} flex flex-col gap-3 py-3.5 pr-2.5 pl-4`}>
      <div className="flex items-start gap-3">
        <span aria-hidden className="mt-0.5 flex size-10 shrink-0 items-center justify-center rounded-xl bg-surface-2 text-ink-2">
          <MapPin className="size-5" />
        </span>
        <div className="min-w-0 flex-1 pt-0.5">
          <p className="text-base leading-snug font-extrabold tracking-[-0.01em] [overflow-wrap:anywhere] text-ink">{p.name}</p>
          <p className="mt-0.5 text-[13px] leading-snug text-ink-3">{meta.join(' · ')}</p>
          {p.goodPercent !== null && (
            <p className="mt-1 inline-flex rounded-md bg-ok-soft px-1.5 py-px text-[12px] font-bold text-ok-ink">
              후기 좋았어요 {p.goodPercent}%
            </p>
          )}
        </div>
        <FavoriteButton place={p} />
      </div>
      <div className="flex gap-2 pr-1.5">
        {site ? (
          <a
            href={p.placeUrl!}
            target="_blank"
            rel="noreferrer"
            className={buttonClass('secondary', 'sm', 'flex-1 gap-0.5 sm:flex-none')}
          >
            지도 보기
            <ArrowUpRight className="size-4 text-ink-3" aria-hidden />
            <span className="sr-only"> ({MAP_SITE[site].label}, 새 창)</span>
          </a>
        ) : (
          <button
            type="button"
            onClick={() => setPicking(true)}
            className={buttonClass('secondary', 'sm', 'flex-1 gap-0.5 sm:flex-none')}
          >
            지도 보기
            <ArrowUpRight className="size-4 text-ink-3" aria-hidden />
          </button>
        )}
        <button type="button" onClick={open} className={buttonClass('primary', 'sm', 'flex-1 sm:flex-none')}>
          <Plus className="size-4" strokeWidth={2.6} aria-hidden />
          여기서 열기
        </button>
      </div>
      {picking && (
        <MapPickSheet
          place={p.name}
          location={p.location}
          note="지도 링크가 붙은 3교시가 있으면 고르지 않고 바로 열려요"
          onClose={() => setPicking(false)}
        />
      )}
    </li>
  )
}
