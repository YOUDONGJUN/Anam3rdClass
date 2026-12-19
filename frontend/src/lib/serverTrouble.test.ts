import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/client'
import { isServerTrouble } from './serverTrouble'

describe('isServerTrouble', () => {
  it('서버 오류(5xx)와 엉뚱한 답은 서버 문제', () => {
    expect(isServerTrouble(new ApiError(500, 'ERROR', ''))).toBe(true)
    expect(isServerTrouble(new ApiError(503, 'ERROR', ''))).toBe(true)
    expect(isServerTrouble(new ApiError(502, 'BAD_RESPONSE', ''))).toBe(true)
  })

  it('인터넷 끊김 · 시간 초과 · 로그인 문제는 아니다', () => {
    expect(isServerTrouble(new ApiError(0, 'NETWORK', ''))).toBe(false)
    expect(isServerTrouble(new ApiError(0, 'TIMEOUT', ''))).toBe(false)
    expect(isServerTrouble(new ApiError(401, 'UNAUTHORIZED', ''))).toBe(false)
    expect(isServerTrouble(new ApiError(404, 'NOT_FOUND', ''))).toBe(false)
    expect(isServerTrouble(new Error('boom'))).toBe(false)
  })
})
