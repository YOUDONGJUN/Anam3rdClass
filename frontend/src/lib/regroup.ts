import type { MeetupDetail, PersonView } from '../api/types'

/**
 * 다시 모이기로 부를 수 있는 원우: 실제로 모인 3교시(DONE)에 내가 함께했을 때, 이름이 보이는 다른 원우.
 * 안 온 원우로 찍힌 원우는 화면에서 알 수 없어서 서버가 조용히 뺀다
 */
export function regroupCandidates(m: Pick<MeetupDetail, 'status' | 'joined' | 'participants'>): PersonView[] {
  if (m.status !== 'DONE' || !m.joined) return []
  return m.participants.filter((p) => !p.me && !p.masked && !p.withdrawn && p.ref != null)
}
