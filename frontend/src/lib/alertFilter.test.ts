import { describe, expect, it } from 'vitest'
import type { MeetupAlertFilter } from '../api/types'
import { alertFilterSummary, isAllMeetups, normalizeAlertFilter, regionShort } from './alertFilter'

const none: MeetupAlertFilter = { days: [], times: [], regions: [] }

describe('원하는 3교시만 알림', () => {
  it('아무것도 안 고르거나 다 고르면 모든 3교시', () => {
    expect(alertFilterSummary(none)).toBe('모든 3교시')
    const everything: MeetupAlertFilter = {
      days: ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'],
      times: ['NIGHT', 'DAY', 'EVENING'],
      regions: [],
    }
    expect(normalizeAlertFilter(everything)).toEqual(none)
    expect(isAllMeetups(everything)).toBe(true)
  })
  it('요일은 평일 · 주말로 묶고, 아니면 주 순서대로', () => {
    expect(alertFilterSummary({ ...none, days: ['FRIDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY'] })).toBe('평일')
    expect(alertFilterSummary({ ...none, days: ['SUNDAY', 'SATURDAY'], times: ['EVENING'] })).toBe('주말 저녁')
    expect(alertFilterSummary({ ...none, days: ['SATURDAY', 'FRIDAY'], times: ['NIGHT', 'EVENING'] })).toBe('금·토 저녁·밤')
  })
  it('지역은 구 이름만, 셋부터는 "외 n곳"', () => {
    expect(regionShort('서울 성북구')).toBe('성북구')
    expect(alertFilterSummary({ ...none, times: ['NIGHT'], regions: ['서울 성북구', '서울 종로구'] })).toBe('밤 · 성북구·종로구')
    expect(alertFilterSummary({ ...none, regions: ['서울 성북구', '서울 종로구', '서울 동대문구'] })).toBe('성북구 외 2곳')
  })
})
