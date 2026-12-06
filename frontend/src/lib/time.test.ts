import { describe, expect, it } from 'vitest'
import {
  calendarParts,
  ceilTo10Minutes,
  formatDaysAway,
  formatSpokenTime,
  formatDateTime,
  formatDayLabel,
  formatLeadTime,
  formatRelative,
  formatRemaining,
  formatTime,
  fromKstInputValue,
  kstAt,
  kstDayKey,
  toKstInputValue,
} from './time'

// 2026-11-23 (월) 20:00 KST
const NOW = new Date('2026-11-23T11:00:00Z')

describe('KST 표시', () => {
  it('UTC 를 한국 시간으로 보여준다', () => {
    expect(formatTime('2026-11-23T13:00:00Z')).toBe('22:00')
    expect(kstDayKey('2026-11-23T15:30:00Z')).toBe('2026-11-24') // KST 자정 넘김
  })

  it('오늘/내일/모레/날짜', () => {
    expect(formatDayLabel('2026-11-23T13:00:00Z', NOW)).toBe('오늘')
    expect(formatDayLabel('2026-11-24T10:00:00Z', NOW)).toBe('내일')
    expect(formatDayLabel('2026-11-25T10:00:00Z', NOW)).toBe('모레')
    expect(formatDayLabel('2026-11-26T10:00:00Z', NOW)).toBe('11월 26일 (목)')
    expect(formatDateTime('2026-11-23T13:00:00Z', NOW)).toBe('오늘 22:00')
  })

  it('남은 시간', () => {
    expect(formatRemaining('2026-11-23T12:20:00Z', NOW)).toBe('1시간 20분')
    expect(formatRemaining('2026-11-23T11:35:00Z', NOW)).toBe('35분')
    expect(formatRemaining('2026-11-25T14:00:00Z', NOW)).toBe('2일 3시간')
    expect(formatRemaining('2026-11-23T10:00:00Z', NOW)).toBe('지남')
  })

  it('작성 시각', () => {
    expect(formatRelative('2026-11-23T10:58:30Z', NOW)).toBe('1분 전')
    expect(formatRelative('2026-11-23T08:00:00Z', NOW)).toBe('3시간 전')
    expect(formatRelative('2026-11-22T08:00:00Z', NOW)).toBe('어제')
    expect(formatRelative('2026-11-02T08:00:00Z', NOW)).toBe('11월 2일')
  })
})

describe('입력값 변환', () => {
  it('datetime-local 은 기기 시간대와 무관하게 KST 로 해석한다', () => {
    expect(fromKstInputValue('2026-11-23T22:00')?.toISOString()).toBe('2026-11-23T13:00:00.000Z')
    expect(toKstInputValue(new Date('2026-11-23T13:00:00Z'))).toBe('2026-11-23T22:00')
    expect(fromKstInputValue('잘못된 값')).toBeNull()
  })

  it('KST 기준 n일 뒤 특정 시각', () => {
    expect(kstAt(NOW, 0, 22).toISOString()).toBe('2026-11-23T13:00:00.000Z')
    expect(kstAt(NOW, 1, 19).toISOString()).toBe('2026-11-24T10:00:00.000Z')
  })

  it('10분 단위 올림', () => {
    expect(ceilTo10Minutes(new Date('2026-11-23T11:03:00Z')).toISOString()).toBe('2026-11-23T11:10:00.000Z')
  })
})

describe('formatLeadTime', () => {
  it('마감이 모임 몇 분 전인지', () => {
    expect(formatLeadTime(0)).toBe('모일 때까지')
    expect(formatLeadTime(10)).toBe('10분 전')
    expect(formatLeadTime(60)).toBe('1시간 전')
    expect(formatLeadTime(180)).toBe('3시간 전')
    expect(formatLeadTime(90)).toBe('1시간 30분 전')
  })
})

describe('언제 한눈에 (달력 · 말로 읽는 시각 · 며칠 뒤)', () => {
  // 2026-12-06 (일) 15:00 KST
  const now = new Date('2026-12-06T06:00:00Z')

  it('달력 한 장', () => {
    expect(calendarParts('2026-12-07T12:30:00Z')).toEqual({ month: '12월', day: '7', weekday: '월요일' })
    expect(calendarParts('2026-12-15T11:00:00Z')).toEqual({ month: '12월', day: '15', weekday: '화요일' })
  })

  it('시각을 말로 읽는다', () => {
    expect(formatSpokenTime('2026-12-07T12:30:00Z')).toBe('밤 9시 30분')
    expect(formatSpokenTime('2026-12-15T11:00:00Z')).toBe('저녁 8시')
    expect(formatSpokenTime('2026-12-07T03:00:00Z')).toBe('낮 12시')
    expect(formatSpokenTime('2026-12-07T15:00:00Z')).toBe('밤 12시')
    expect(formatSpokenTime('2026-12-07T16:10:00Z')).toBe('새벽 1시 10분')
    expect(formatSpokenTime('2026-12-07T06:00:00Z')).toBe('오후 3시')
    expect(formatSpokenTime('2026-12-07T01:00:00Z')).toBe('오전 10시')
  })

  it('며칠 뒤인지 (오늘 · 내일은 눈에 띄게)', () => {
    expect(formatDaysAway('2026-12-06T12:00:00Z', now)).toEqual({ label: '오늘', soon: true })
    expect(formatDaysAway('2026-12-07T12:30:00Z', now)).toEqual({ label: '내일', soon: true })
    expect(formatDaysAway('2026-12-08T12:30:00Z', now)).toEqual({ label: '모레', soon: false })
    expect(formatDaysAway('2026-12-15T11:00:00Z', now)).toEqual({ label: '9일 뒤', soon: false })
    expect(formatDaysAway('2026-12-03T11:00:00Z', now)).toEqual({ label: '3일 전', soon: false })
  })
})
