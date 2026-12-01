import { useRef, useState, type FormEvent } from 'react'
import { Check, LoaderCircle, Plus, Search, X } from 'lucide-react'
import { api } from '../../api/client'
import type { AfterOptionDraft } from '../../api/chat'
import type { GeoPoint, PlaceHit, PlaceSearchResult } from '../../api/types'
import { distanceMeters, formatDistance, nearestFirst } from '../../lib/geo'
import { BottomSheet } from '../BottomSheet'
import { Button } from '../ui'
import { inputClass } from '../styles'

/** 2차 카드의 장소 후보 (서버 ChatPolls.AFTER_MAX_OPTIONS) */
const AFTER_MAX = 6
/** 자주 찾는 2차 */
const KINDS = ['술집', '포차', '호프', '이자카야', '노래방', '카페'] as const

/**
 * "2차 갈 사람?" 카드 열기: 1차 근처 가게를 찾아 후보로 고르거나 직접 적는다 (1~6곳).
 * 카드를 올리면 함께한 원우에게 알림이 가고, 각자 가고 싶은 곳을 고르거나 "집 갈래요"를 누른다
 */
export function AfterSheet({
  meetupId,
  origin,
  onClose,
  onCreate,
}: {
  meetupId: number
  /** 1차 장소 (거리 표시 · 가까운 순) */
  origin: GeoPoint | null
  onClose: () => void
  onCreate: (options: AfterOptionDraft[]) => Promise<void>
}) {
  const [query, setQuery] = useState('')
  const [hits, setHits] = useState<PlaceHit[] | null>(null)
  const [searching, setSearching] = useState(false)
  const [unavailable, setUnavailable] = useState(false)
  const [picked, setPicked] = useState<AfterOptionDraft[]>([])
  const [own, setOwn] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const seq = useRef(0)
  const full = picked.length >= AFTER_MAX

  async function search(q: string) {
    const word = q.trim()
    if (!word) return
    const mine = ++seq.current
    setQuery(word)
    setSearching(true)
    setError(null)
    try {
      const res = await api<PlaceSearchResult>(`/api/meetups/${meetupId}/chat/after/places?q=${encodeURIComponent(word)}`)
      if (mine !== seq.current) return
      setUnavailable(!res.available)
      setHits(nearestFirst(res.places, origin).slice(0, 8))
    } catch (e) {
      if (mine === seq.current) setError(e instanceof Error ? e.message : '찾지 못했어요')
    } finally {
      if (mine === seq.current) setSearching(false)
    }
  }

  const has = (label: string) => picked.some((p) => p.label === label)

  function toggle(hit: PlaceHit) {
    const label = hit.name.slice(0, 40)
    if (has(label)) setPicked((list) => list.filter((p) => p.label !== label))
    else if (!full) setPicked((list) => [...list, { label, location: hit.location }])
  }

  function addOwn(e?: FormEvent) {
    e?.preventDefault()
    const label = own.trim().slice(0, 40)
    if (!label || has(label) || full) return
    setPicked((list) => [...list, { label, location: null }])
    setOwn('')
  }

  async function submit() {
    if (picked.length === 0 || busy) return
    setBusy(true)
    setError(null)
    try {
      await onCreate(picked)
      onClose()
    } catch (err) {
      setError(err instanceof Error ? err.message : '2차 카드를 올리지 못했어요')
      setBusy(false)
    }
  }

  return (
    <BottomSheet
      title="🍻 2차 갈 사람?"
      onClose={onClose}
      footer={
        <Button size="lg" className="w-full" disabled={picked.length === 0 || busy} loading={busy} onClick={() => void submit()}>
          {picked.length === 0 ? '장소를 골라 주세요' : `${picked.length}곳으로 2차 카드 올리기`}
        </Button>
      }
    >
      <div className="flex flex-col gap-4">
        <p className="text-[14px] leading-relaxed text-ink-2">
          후보를 올리면 함께한 원우에게 알림이 가요. 각자 가고 싶은 곳을 고르거나 &lsquo;집 갈래요&rsquo;를 눌러요.
        </p>

        {/* 고른 후보 */}
        <section aria-labelledby="after-picked">
          <h3 id="after-picked" className="mb-1.5 text-[14px] font-semibold text-ink">
            후보 <span className="tabular text-ink-3">{picked.length}/{AFTER_MAX}</span>
          </h3>
          {picked.length === 0 ? (
            <p className="rounded-xl bg-surface-2 px-3 py-2.5 text-[13px] text-ink-3">아래에서 찾거나 직접 적어 주세요</p>
          ) : (
            <ul className="flex flex-wrap gap-1.5">
              {picked.map((p) => (
                <li key={p.label} className="flex max-w-full items-center gap-1 rounded-full bg-accent/12 py-1 pr-1 pl-3 text-[14px] font-semibold text-ink">
                  <span className="min-w-0 truncate">{p.label}</span>
                  <button
                    type="button"
                    aria-label={`${p.label} 빼기`}
                    onClick={() => setPicked((list) => list.filter((x) => x.label !== p.label))}
                    className="flex size-8 shrink-0 items-center justify-center rounded-full text-ink-3 hover:bg-surface hover:text-ink"
                  >
                    <X className="size-4" aria-hidden />
                  </button>
                </li>
              ))}
            </ul>
          )}
        </section>

        {/* 1차 근처에서 찾기 */}
        <section aria-labelledby="after-find" className="flex flex-col gap-2">
          <h3 id="after-find" className="text-[14px] font-semibold text-ink">
            1차 근처에서 찾기
          </h3>
          <div className="flex flex-wrap gap-1.5">
            {KINDS.map((k) => (
              <button
                key={k}
                type="button"
                aria-pressed={query === k}
                onClick={() => void search(k)}
                className={`h-9 rounded-full border px-3 text-[14px] font-semibold transition-colors ${
                  query === k ? 'border-accent bg-accent text-on-accent' : 'border-line-strong bg-surface text-ink-2 hover:border-accent'
                }`}
              >
                {k}
              </button>
            ))}
          </div>
          <form
            onSubmit={(e) => {
              e.preventDefault()
              void search((e.currentTarget.elements.namedItem('q') as HTMLInputElement).value)
            }}
            className="flex gap-2"
          >
            <input name="q" maxLength={40} placeholder="가게 이름으로 찾기" aria-label="가게 찾기" className={`${inputClass} min-w-0 flex-1`} />
            <button
              type="submit"
              aria-label="찾기"
              className="flex size-12 shrink-0 items-center justify-center rounded-xl border border-line-strong text-ink-2 hover:border-accent hover:text-ink"
            >
              {searching ? <LoaderCircle className="size-5 animate-spin" aria-hidden /> : <Search className="size-5" aria-hidden />}
            </button>
          </form>
          {unavailable ? (
            <p className="text-[13px] text-ink-3">지금은 장소 검색을 쓸 수 없어요. 아래에 직접 적어 주세요.</p>
          ) : (
            hits !== null &&
            (hits.length === 0 ? (
              <p className="text-[13px] text-ink-3">&lsquo;{query}&rsquo; 근처 가게를 찾지 못했어요</p>
            ) : (
              <ul className="flex flex-col divide-y divide-line rounded-xl border border-line" aria-label="찾은 가게">
                {hits.map((h) => {
                  const on = has(h.name.slice(0, 40))
                  return (
                    <li key={`${h.name}-${h.location.lat}-${h.location.lng}`}>
                      <button
                        type="button"
                        role="checkbox"
                        aria-checked={on}
                        disabled={!on && full}
                        onClick={() => toggle(h)}
                        className="flex min-h-12 w-full items-center gap-2.5 px-3 py-2 text-left disabled:opacity-45"
                      >
                        <span
                          className={`flex size-5 shrink-0 items-center justify-center rounded-md border ${
                            on ? 'border-accent bg-accent text-on-accent' : 'border-line-strong'
                          }`}
                          aria-hidden
                        >
                          {on && <Check className="size-3.5" strokeWidth={3} />}
                        </span>
                        <span className="min-w-0 flex-1">
                          <span className="block text-[15px] font-semibold [overflow-wrap:anywhere] text-ink">{h.name}</span>
                          <span className="block truncate text-[12px] text-ink-3">
                            {[origin ? formatDistance(distanceMeters(origin, h.location)) : null, h.category].filter(Boolean).join(' · ')}
                          </span>
                        </span>
                      </button>
                    </li>
                  )
                })}
              </ul>
            ))
          )}
        </section>

        {/* 직접 적기 */}
        <form onSubmit={addOwn} className="flex flex-col gap-1.5">
          <label htmlFor="after-own" className="text-[14px] font-semibold text-ink">
            직접 적기
          </label>
          <div className="flex gap-2">
            <input
              id="after-own"
              value={own}
              maxLength={40}
              onChange={(e) => setOwn(e.target.value)}
              placeholder="예: 학교 앞 포차"
              className={`${inputClass} min-w-0 flex-1`}
            />
            <button
              type="submit"
              disabled={!own.trim() || full}
              aria-label="후보에 더하기"
              className="flex size-12 shrink-0 items-center justify-center rounded-xl border border-line-strong text-ink-2 hover:border-accent hover:text-ink disabled:opacity-40"
            >
              <Plus className="size-5" aria-hidden />
            </button>
          </div>
        </form>

        {error && (
          <p role="alert" className="text-[14px] font-semibold text-danger-ink">
            {error}
          </p>
        )}
      </div>
    </BottomSheet>
  )
}
