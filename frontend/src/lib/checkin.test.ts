import { describe, expect, it } from 'vitest'
import type { PersonView } from '../api/types'
import { checkinLink, linkCode } from './checkin'
import { noShowPrefill } from './feedback'

const person = (over: Partial<PersonView>): PersonView => ({
  name: '이안암',
  cohortLabel: '60기',
  departmentLabel: null,
  school: { code: 'korea', shortName: '고려대' } as PersonView['school'],
  me: false,
  host: false,
  owner: false,
  masked: false,
  ref: 2,
  crowns: [],
  withdrawn: false,
  ...over,
})

describe('checkin', () => {
  it('QR 주소 · 링크의 숫자', () => {
    expect(checkinLink('https://anam3.onrender.com', 12, '0427')).toBe('https://anam3.onrender.com/meetups/12/checkin?c=0427')
    expect(linkCode('0427')).toBe('0427')
    expect(linkCode(' 0427 ')).toBe('0427')
    expect(linkCode('427')).toBeNull()
    expect(linkCode('abcd')).toBeNull()
    expect(linkCode(null)).toBeNull()
  })

  it('체크인을 쓴 3교시만 체크인하지 않은 원우를 안 온 원우로 미리 고른다', () => {
    const people = [
      person({ me: true, ref: 1, checkedIn: true }),
      person({ ref: 2, checkedIn: true }),
      person({ ref: 3, checkedIn: false }),
      person({ ref: 4, checkedIn: false, withdrawn: true }),
      person({ ref: 5 }), // 예전 서버: 모름 → 고르지 않는다
    ]
    expect(noShowPrefill(people, true)).toEqual([3])
    expect(noShowPrefill(people, false)).toEqual([])
    expect(noShowPrefill(people, undefined)).toEqual([])
  })
})
