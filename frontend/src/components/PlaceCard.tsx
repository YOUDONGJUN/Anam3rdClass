import { useState } from 'react'
import { Link } from 'react-router'
import { ArrowUpRight, MapPin, Pencil } from 'lucide-react'
import type { GeoPoint, MeetupDetail } from '../api/types'
import { MAP_PROVIDERS, MAP_SITE, mapSiteOf, placeLabel } from '../lib/map'
import { formatDateTime } from '../lib/time'
import { BottomSheet } from './BottomSheet'
import { FavoriteButton } from './FavoriteButton'
import { buttonClass } from './styles'

/**
 * 어디서: 가게 이름 + 어느 지도 링크인지 + [지도 보기] 하나.
 * 연 사람이 지도 링크를 붙였으면 그 링크를 바로 열고, 없으면 카카오맵 · 네이버지도 중에서 고른다
 * (네이버 링크를 붙였는데 카카오맵 버튼이 같이 뜨면 헷갈려서).
 */
export function PlaceCard({ m, now }: { m: MeetupDetail; now: Date }) {
  const [picking, setPicking] = useState(false)
  // 장소 칸에 링크만 써 넣은 예전 3교시: 그 링크가 곧 지도 링크
  const legacy = mapSiteOf(m.place) !== null
  const url = mapSiteOf(m.placeUrl) ? m.placeUrl! : legacy ? m.place : null
  const site = mapSiteOf(url)
  const sub = site
    ? [MAP_SITE[site].label, m.region].filter(Boolean).join(' · ')
    : (m.region ?? '이름으로 지도에서 찾아요')

  // 좁은 폰에서는 가게 이름을 한 줄 다 쓰고 ★ · [지도 보기]를 아랫줄 오른쪽으로 내린다 (이름이 한 글자씩 세로로 끊기지 않게)
  return (
    <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5 rounded-2xl border border-line-strong bg-surface py-2.5 pr-2.5 pl-3">
      <div className="flex min-w-0 flex-[1_1_13rem] items-center gap-3">
        <span
          aria-hidden
          className="flex size-10 shrink-0 items-center justify-center rounded-xl bg-surface-2 text-ink-2"
        >
          <MapPin className="size-5" />
        </span>
        <div className="min-w-0 flex-1">
          <p className="text-base leading-snug font-extrabold tracking-[-0.01em] break-keep [overflow-wrap:anywhere] text-ink">
            <span className="sr-only">장소 </span>
            {placeLabel(m.place)}
            {m.placeConfirmedAt && (
              <span
                title={`${formatDateTime(m.placeConfirmedAt, now)} 연 사람이 확정`}
                className="ml-1.5 inline-flex rounded-md bg-ok-soft px-1.5 py-px align-[2px] text-[12px] font-bold whitespace-nowrap text-ok-ink"
              >
                장소 확정
              </span>
            )}
          </p>
          <p className="mt-0.5 flex min-w-0 items-center gap-1.5 text-[12.5px] font-semibold text-ink-3">
            {site && (
              <span aria-hidden className="size-2.5 shrink-0 rounded-[3px]" style={{ backgroundColor: MAP_SITE[site].color }} />
            )}
            <span className="truncate">{sub}</span>
          </p>
          {legacy && m.canEdit && (
            <Link
              to={`/meetups/${m.id}/edit`}
              className="hit mt-1 inline-flex items-center gap-1 text-[13px] font-bold text-accent-ink underline underline-offset-2"
            >
              <Pencil className="size-3.5" aria-hidden />
              가게 이름 적기
            </Link>
          )}
        </div>
      </div>
      <div className="ml-auto flex shrink-0 items-center gap-1.5">
        {!legacy && (
          <FavoriteButton place={{ name: m.place, location: m.location ?? null, region: m.region ?? null, placeUrl: url }} />
        )}
        {url ? (
          <a href={url} target="_blank" rel="noreferrer" className={buttonClass('secondary', 'sm', 'shrink-0 gap-0.5')}>
            지도 보기
            <ArrowUpRight className="size-4 text-ink-3" aria-hidden />
            <span className="sr-only"> ({MAP_SITE[site!].label}, 새 창)</span>
          </a>
        ) : (
          <button
            type="button"
            onClick={() => setPicking(true)}
            className={buttonClass('secondary', 'sm', 'shrink-0 gap-0.5')}
          >
            지도 보기
            <ArrowUpRight className="size-4 text-ink-3" aria-hidden />
          </button>
        )}
      </div>
      {picking && <MapPickSheet place={m.place} location={m.location ?? null} onClose={() => setPicking(false)} />}
    </div>
  )
}

/** 지도 링크가 없을 때: 어느 지도로 볼지 고른다 (가게 모음도 쓴다) */
export function MapPickSheet({
  place,
  location,
  note = '연 사람이 지도 링크를 붙이면 고르지 않고 바로 열려요',
  onClose,
}: {
  place: string
  location: GeoPoint | null
  note?: string
  onClose: () => void
}) {
  return (
    <BottomSheet title={placeLabel(place)} onClose={onClose}>
      <p className="text-[14.5px] text-ink-3">어느 지도로 볼까요?</p>
      <div className="mt-4 flex flex-col gap-2.5">
        {MAP_PROVIDERS.map((p) => (
          <a
            key={p.label}
            href={p.url(place, location)}
            target="_blank"
            rel="noreferrer"
            onClick={onClose}
            className="key key-line flex h-14 items-center gap-3 rounded-2xl border border-line-strong bg-surface px-4 text-base font-extrabold text-ink hover:bg-surface-2"
          >
            <span aria-hidden className="size-3.5 shrink-0 rounded" style={{ backgroundColor: p.color }} />
            <span className="flex-1">{p.label}에서 보기</span>
            <ArrowUpRight className="size-[18px] text-ink-3" aria-hidden />
            <span className="sr-only">(새 창)</span>
          </a>
        ))}
      </div>
      <p className="mt-4 text-center text-[13px] text-ink-3">{note}</p>
    </BottomSheet>
  )
}
