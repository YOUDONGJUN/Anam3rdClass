import { describe, expect, it } from 'vitest'
import { cohortLimitOf, graduateSchoolOf } from './graduateSchool'

const ku = { graduateSchool: 'SW·AI융합대학원', latestCohort: 62 }

describe('특수대학원: 학과의 대학원 · 기수 범위', () => {
  it('학과에 대학원이 없으면 학교의 대학원', () => {
    expect(graduateSchoolOf({ graduateSchool: null }, ku)).toBe('SW·AI융합대학원')
    expect(graduateSchoolOf({ graduateSchool: '교육대학원' }, ku)).toBe('교육대학원')
    expect(graduateSchoolOf({ graduateSchool: null }, undefined)).toBeNull()
  })
  it('학과에 최신 기수가 없으면 학교의 최신 기수', () => {
    expect(cohortLimitOf({ latestCohort: null }, ku)).toBe(62)
    expect(cohortLimitOf({ latestCohort: undefined }, ku)).toBe(62)
    expect(cohortLimitOf({ latestCohort: 99 }, ku)).toBe(99)
    expect(cohortLimitOf(null, ku)).toBe(62)
    expect(cohortLimitOf(null, undefined)).toBe(0)
  })
})
