import { useEffect } from 'react'

/**
 * 쓰던 내용이 있는 화면에서 나가기 전에 묻기.
 * 화면 안의 [뒤로]·[취소] 버튼과 안드로이드 뒤로가기는 confirmLeave() 를 거친다.
 * 아이폰 밀어서 뒤로는 물을 수 없어서, 지킬 내용이 있는 동안은 밀기를 막는다 (hasLeaveGuard · onLeaveGuardChange).
 * 새로고침·탭 닫기는 브라우저가 묻는다 (beforeunload). 웹 브라우저의 뒤로 버튼은 막을 수 없어서,
 * 3교시 열기는 따로 임시저장한다 (readSaved · writeSaved — 앱이 닫혀도 남는다).
 */
let guard: (() => boolean) | null = null
const listeners = new Set<() => void>()

function setGuard(next: (() => boolean) | null) {
  guard = next
  listeners.forEach((fn) => fn())
}

/** 나가도 되는지. 지킬 내용이 없으면 바로 true */
export function confirmLeave(): boolean {
  return guard ? guard() : true
}

/** 지금 나가기 전에 물어야 하는지 */
export function hasLeaveGuard(): boolean {
  return guard !== null
}

/** 물어야 하는지가 바뀌면 부른다. 해제 함수를 돌려준다 */
export function onLeaveGuardChange(fn: () => void): () => void {
  listeners.add(fn)
  return () => void listeners.delete(fn)
}

/** active 인 동안 나가기 전에 message 로 묻는다 */
export function useLeaveGuard(active: boolean, message = '쓰던 내용이 사라져요. 나갈까요?') {
  useEffect(() => {
    if (!active) return
    const ask = () => window.confirm(message)
    setGuard(ask)
    const onBeforeUnload = (e: BeforeUnloadEvent) => e.preventDefault()
    window.addEventListener('beforeunload', onBeforeUnload)
    return () => {
      if (guard === ask) setGuard(null)
      window.removeEventListener('beforeunload', onBeforeUnload)
    }
  }, [active, message])
}

/** sessionStorage 읽기·쓰기 — 탭을 닫으면 버려도 되는 화면 상태 (피드 필터). 사생활 보호 창 등에서 막혀도 화면은 그대로 돈다 */
export function readDraft<T>(key: string): T | null {
  try {
    const raw = window.sessionStorage.getItem(key)
    return raw ? (JSON.parse(raw) as T) : null
  } catch {
    return null
  }
}

export function writeDraft(key: string, value: unknown | null) {
  try {
    if (value === null) window.sessionStorage.removeItem(key)
    else window.sessionStorage.setItem(key, JSON.stringify(value))
  } catch {
    // 저장이 막혀 있으면 임시저장 없이 쓴다
  }
}

/** 앱이 닫혀도 남는 임시저장 (localStorage) 의 키 앞머리 — 로그아웃하면 한꺼번에 지운다 */
const SAVED_PREFIX = 'anam3.saved.'

/**
 * 앱이 닫혀도 남는 임시저장 읽기 (폰에서 메일 앱 · 카카오톡에 다녀오는 사이 앱이 닫혀도 이어 쓰게).
 * ttlMs 가 지난 것은 버린다
 */
export function readSaved<T>(key: string, ttlMs: number, now: number = Date.now()): T | null {
  try {
    const raw = window.localStorage.getItem(SAVED_PREFIX + key)
    if (!raw) return null
    const saved = JSON.parse(raw) as { at?: unknown; value?: unknown }
    if (typeof saved.at !== 'number' || now - saved.at > ttlMs || saved.value == null) {
      window.localStorage.removeItem(SAVED_PREFIX + key)
      return null
    }
    return saved.value as T
  } catch {
    return null
  }
}

/** 앱이 닫혀도 남는 임시저장 쓰기 (null 이면 지운다) */
export function writeSaved(key: string, value: unknown | null, now: number = Date.now()) {
  try {
    if (value === null) window.localStorage.removeItem(SAVED_PREFIX + key)
    else window.localStorage.setItem(SAVED_PREFIX + key, JSON.stringify({ at: now, value }))
  } catch {
    // 저장이 막혀 있으면 임시저장 없이 쓴다
  }
}

/** 로그아웃: 이 기기로 다른 사람이 로그인해도 내가 쓰던 내용이 보이지 않게 */
export function clearSaved() {
  try {
    const keys: string[] = []
    for (let i = 0; i < window.localStorage.length; i++) {
      const k = window.localStorage.key(i)
      if (k?.startsWith(SAVED_PREFIX)) keys.push(k)
    }
    keys.forEach((k) => window.localStorage.removeItem(k))
  } catch {
    // 저장소가 막혀 있으면 지울 것도 없다
  }
}
