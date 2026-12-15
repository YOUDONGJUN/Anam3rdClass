import { describe, expect, it } from 'vitest'
import type { PersonView } from '../api/types'
import { regroupCandidates } from './regroup'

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

describe('regroupCandidates', () => {
  const participants = [
    person({ name: '김고대', me: true, host: true, ref: 1 }),
    person({ ref: 2 }),
    person({ name: '탈퇴한 원우', withdrawn: true, ref: 3 }),
    person({ name: '박*랑', masked: true, ref: 4 }),
    person({ name: '최석탑', ref: null }),
  ]

  it('실제로 모인 3교시에서 나를 뺀, 이름이 보이는 원우만', () => {
    expect(regroupCandidates({ status: 'DONE', joined: true, participants }).map((p) => p.ref)).toEqual([2])
  })

  it('모이기 전이거나 함께하지 않았으면 아무도 없다', () => {
    expect(regroupCandidates({ status: 'CONFIRMED', joined: true, participants })).toEqual([])
    expect(regroupCandidates({ status: 'DONE', joined: false, participants })).toEqual([])
  })
})
