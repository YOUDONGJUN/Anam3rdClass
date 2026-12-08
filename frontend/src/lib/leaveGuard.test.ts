import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { clearSaved, readSaved, writeSaved } from './leaveGuard'

/** localStorage 흉내 (key · length 까지) */
function fakeStorage() {
  const store = new Map<string, string>()
  return {
    store,
    getItem: (k: string) => store.get(k) ?? null,
    setItem: (k: string, v: string) => void store.set(k, String(v)),
    removeItem: (k: string) => void store.delete(k),
    key: (i: number) => [...store.keys()][i] ?? null,
    get length() {
      return store.size
    },
  }
}

describe('앱이 닫혀도 남는 임시저장', () => {
  let storage: ReturnType<typeof fakeStorage>
  beforeEach(() => {
    storage = fakeStorage()
    vi.stubGlobal('window', { localStorage: storage })
  })
  afterEach(() => vi.unstubAllGlobals())

  it('쓴 것을 그대로 읽고, null 을 쓰면 지운다', () => {
    writeSaved('meetupDraft', { title: '치맥' }, 1_000)
    expect(readSaved('meetupDraft', 60_000, 2_000)).toEqual({ title: '치맥' })
    writeSaved('meetupDraft', null)
    expect(readSaved('meetupDraft', 60_000, 2_000)).toBeNull()
  })

  it('기한이 지나면 버리고 저장소에서도 지운다', () => {
    writeSaved('meetupDraft', { title: '치맥' }, 1_000)
    expect(readSaved('meetupDraft', 60_000, 61_001)).toBeNull()
    expect(storage.store.size).toBe(0)
  })

  it('망가진 값은 없는 것으로', () => {
    storage.setItem('anam3.saved.meetupDraft', '{망가진')
    expect(readSaved('meetupDraft', 60_000)).toBeNull()
    storage.setItem('anam3.saved.meetupDraft', JSON.stringify({ value: { title: 'x' } })) // 쓴 때가 없다
    expect(readSaved('meetupDraft', 60_000)).toBeNull()
  })

  it('로그아웃하면 임시저장만 모두 지운다 (다른 값은 그대로)', () => {
    writeSaved('a', 1)
    writeSaved('b', 2)
    storage.setItem('anam3.token', 't')
    clearSaved()
    expect([...storage.store.keys()]).toEqual(['anam3.token'])
  })

  it('저장소가 막혀 있어도 화면은 돈다', () => {
    vi.stubGlobal('window', {
      get localStorage(): Storage {
        throw new Error('막힘')
      },
    })
    expect(() => writeSaved('a', 1)).not.toThrow()
    expect(readSaved('a', 1_000)).toBeNull()
    expect(() => clearSaved()).not.toThrow()
  })
})
