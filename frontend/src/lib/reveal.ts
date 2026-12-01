// 성사 순간 이름 공개: 3교시가 성사된 뒤 처음 상세를 열면, 가려졌던 이름이 한 장씩 뒤집히며 실명이 보인다.
// 한 번 본 3교시는 이 폰(브라우저)에 적어 두고 다시 보이지 않는다 (다른 폰에서는 한 번 더 볼 수 있다).
import type { MeetupDetail, PersonView } from '../api/types'

const SEEN_KEY = 'anam3.revealSeen'
/** 적어 두는 3교시 수 (오래된 것부터 지운다) */
const SEEN_MAX = 200
/** 카드로 보이는 사람 수 (나머지는 "+N명") */
export const REVEAL_CARDS = 12

/** 이 사람은 성사 전에도 이름이 보였다 (나 · 대학원장 · 탈퇴한 원우) → 뒤집지 않는다 */
export function wasVisible(p: PersonView): boolean {
  return p.me || p.owner || p.withdrawn
}

/** 이름 공개를 보여 줄 3교시: 내가 함께하는 성사된 3교시에 나 말고 실명으로 처음 보는 원우가 있다 */
export function shouldReveal(m: MeetupDetail): boolean {
  return m.joined && m.revealed && m.status === 'CONFIRMED' && m.participants.some((p) => !wasVisible(p) && !p.masked)
}

/** 보여 줄 순서: 처음 보는 원우 먼저(연 사람이 맨 앞), 나는 맨 뒤 */
export function revealOrder(people: PersonView[]): PersonView[] {
  const rank = (p: PersonView) => (p.me ? 3 : wasVisible(p) ? 2 : p.host ? 0 : 1)
  return [...people].sort((a, b) => rank(a) - rank(b))
}

export function readRevealSeen(): Set<number> {
  try {
    const raw = JSON.parse(localStorage.getItem(SEEN_KEY) ?? '[]') as unknown
    return new Set(Array.isArray(raw) ? raw.filter((x): x is number => typeof x === 'number') : [])
  } catch {
    return new Set()
  }
}

export function markRevealSeen(meetupId: number): void {
  try {
    const list = [...readRevealSeen()].filter((x) => x !== meetupId)
    list.push(meetupId)
    localStorage.setItem(SEEN_KEY, JSON.stringify(list.slice(-SEEN_MAX)))
  } catch {
    // 저장이 막힌 브라우저: 다음에 열면 한 번 더 보인다
  }
}
