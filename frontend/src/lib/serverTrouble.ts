import { ApiError } from '../api/client'

/**
 * 서버 쪽 문제인지 (5xx · 엉뚱한 답). 이럴 때 "깨우는 중" 스피너만 돌리면 원우는 끝없이 기다린다.
 * 인터넷 끊김(NETWORK) · 시간 초과(TIMEOUT, 폰 쪽 인터넷일 수 있다) · 로그인 문제(4xx)는 아니다
 */
export function isServerTrouble(e: unknown): boolean {
  return e instanceof ApiError && (e.status >= 500 || e.code === 'BAD_RESPONSE')
}
