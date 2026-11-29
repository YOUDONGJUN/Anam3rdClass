// 관리 화면 여러 탭이 함께 쓰는 것
import { useAuth } from '../../auth/AuthContext'

export type Tab = 'home' | 'members' | 'reports' | 'meetups' | 'schools' | 'stats' | 'actions' | 'errors'

export const PAGE_SIZE = 20

export function useIsOwner() {
  return useAuth().member?.role === 'OWNER'
}

/** 최신 기수를 아직 공개 자료 임시값(99)으로 둔 학교 */
export const PLACEHOLDER_COHORT = 99
