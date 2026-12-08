import { useEffect, useState, useSyncExternalStore } from 'react'
import { isSlowNow, subscribeSlow } from '../api/client'
import { onlineManager } from '@tanstack/react-query'

/** 일정 간격으로 갱신되는 현재 시각 (남은 시간 표시용) */
export function useNow(intervalMs = 30_000): Date {
  const [now, setNow] = useState(() => new Date())
  useEffect(() => {
    const id = window.setInterval(() => setNow(new Date()), intervalMs)
    return () => window.clearInterval(id)
  }, [intervalMs])
  return now
}

/** 서버 응답이 3.5초 넘게 늦어지는 중인지 (무료 서버 깨우는 중) */
export function useSlowServer(): boolean {
  return useSyncExternalStore(subscribeSlow, isSlowNow, () => false)
}

/** 인터넷이 끊겼는지 (폰·브라우저가 알려 주는 대로). 다시 연결되면 react-query 가 저절로 새로 불러온다 */
export function useOffline(): boolean {
  return !useSyncExternalStore(
    (listener) => onlineManager.subscribe(listener),
    () => onlineManager.isOnline(),
    () => true,
  )
}

/**
 * 요소의 높이(px): [ref 에 넘길 함수, 높이]. 그려지지 않았거나 숨겨졌으면 0 — 크기가 바뀌면 따라간다.
 * 요소가 나중에 생기거나 사라져도(조건부로 그리는 막대) 따라가게 ref 함수로 받는다
 */
export function useElementHeight<T extends HTMLElement>(): [(el: T | null) => void, number] {
  const [el, setEl] = useState<T | null>(null)
  const [height, setHeight] = useState(0)
  useEffect(() => {
    if (!el) return
    const measure = () => setHeight(el.offsetHeight)
    measure()
    if (typeof ResizeObserver === 'undefined') return
    const observer = new ResizeObserver(measure)
    observer.observe(el)
    return () => observer.disconnect()
  }, [el])
  return [setEl, el ? height : 0]
}

/** 값이 delayMs 동안 그대로일 때만 따라오는 값 (입력할 때마다 찾지 않게) */
export function useDebounced<T>(value: T, delayMs: number): T {
  const [settled, setSettled] = useState(value)
  useEffect(() => {
    const id = window.setTimeout(() => setSettled(value), delayMs)
    return () => window.clearTimeout(id)
  }, [value, delayMs])
  return settled
}
