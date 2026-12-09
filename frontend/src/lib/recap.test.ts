import { describe, expect, it } from 'vitest'
import type { Recap } from '../api/types'
import { cardFacts, contrast, daysSince, periodLabel, weekdayLabel } from './recap'

const base: Recap = {
  period: '2026-2',
  periods: [
    { key: 'all', label: '지금까지' },
    { key: '2026-2', label: '2026년 2학기' },
  ],
  meetups: 3,
  hosted: 1,
  people: 4,
  topPeople: [{ name: '김고대', count: 2 }],
  places: 2,
  topPlaces: [{ name: '참새방앗간', count: 2 }],
  topCategory: 'BEER',
  topWeekday: 'THURSDAY',
  firstMetAt: '2026-09-03T11:00:00Z',
}

describe('recap', () => {
  it('기간 이름 · 요일', () => {
    expect(periodLabel(base)).toBe('2026년 2학기')
    expect(periodLabel({ ...base, period: '2025-1' })).toBe('지금까지')
    expect(weekdayLabel('THURSDAY')).toBe('목요일')
    expect(weekdayLabel(null)).toBeNull()
  })

  it('공유 이미지에는 원우 이름이 들어가지 않는다', () => {
    const facts = cardFacts(base)
    expect(facts).toEqual([
      { label: '많이 모인 요일', value: '목요일' },
      { label: '많이 마신 것', value: '맥주' },
    ])
    expect(JSON.stringify(facts)).not.toContain('김고대')
    expect(cardFacts({ ...base, topCategory: null, topWeekday: null })).toEqual([])
  })

  it('첫 3교시부터 지난 날', () => {
    expect(daysSince('2026-09-03T11:00:00Z', new Date('2026-09-13T12:00:00Z'))).toBe(10)
    expect(daysSince('2026-09-03T11:00:00Z', new Date('2026-09-01T00:00:00Z'))).toBe(0)
  })

  it('색 대비: 같은 색은 1, 흰색과 검은색은 21', () => {
    expect(contrast([139, 0, 41], [139, 0, 41])).toBeCloseTo(1)
    expect(contrast([255, 255, 255], [0, 0, 0])).toBeCloseTo(21)
  })
})
